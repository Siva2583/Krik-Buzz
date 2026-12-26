package com.krikbuzz.live.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.ball.Ball;
import com.krikbuzz.live.ball.BallRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.PongMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class BallWebSocketHandler extends AbstractWebSocketHandler {
    private static final Logger log = LoggerFactory.getLogger(BallWebSocketHandler.class);
    private static final int MAX_QUEUED = 256;

    private final BallRepository repository;
    private final ObjectMapper mapper;
    private final ConcurrentMap<String, ClientState> clients = new ConcurrentHashMap<>();

    public BallWebSocketHandler(BallRepository repository, ObjectMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        Map<String, String> query = query(session.getUri());
        String matchId = query.get("matchId");
        if (matchId == null || matchId.isBlank() || matchId.length() > 64) {
            session.close(CloseStatus.BAD_DATA);
            return;
        }

        final long since;
        try {
            since = Long.parseLong(query.getOrDefault("since", "0"));
            if (since < 0) {
                throw new NumberFormatException("since must be non-negative");
            }
        } catch (NumberFormatException ex) {
            session.close(CloseStatus.BAD_DATA);
            return;
        }

        // Register before querying history. Any deliveries committed during replay are buffered.
        ClientState state = new ClientState(session, matchId);
        clients.put(session.getId(), state);

        final List<Ball> replay;
        try {
            replay = repository.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(matchId, since);
        } catch (RuntimeException ex) {
            clients.remove(session.getId(), state);
            session.close(CloseStatus.SERVER_ERROR);
            throw ex;
        }

        synchronized (state) {
            for (Ball ball : replay) {
                if (!state.enqueue(ballMessage(ball))) {
                    return;
                }
            }
            state.lastSeq = replay.isEmpty() ? since : replay.get(replay.size() - 1).getSeq();

            while (!state.ballBuffer.isEmpty()) {
                Ball pending = state.ballBuffer.removeFirst();
                if (pending.getSeq() > state.lastSeq) {
                    if (!state.enqueue(ballMessage(pending))) {
                        return;
                    }
                    state.lastSeq = pending.getSeq();
                }
            }
            while (!state.eventBuffer.isEmpty()) {
                if (!state.enqueue(state.eventBuffer.removeFirst())) {
                    return;
                }
            }
            state.catchingUp = false;
        }
        state.startSender();
    }

    /** Serialize one ball frame once, then enqueue it for every subscriber of that match. */
    public void broadcastBall(Ball ball) {
        final String json = ballMessage(ball);
        for (ClientState state : clients.values()) {
            if (!state.matchId.equals(ball.getMatchId())) {
                continue;
            }
            synchronized (state) {
                if (!state.session.isOpen()) {
                    continue;
                }
                if (state.catchingUp) {
                    state.bufferBall(ball);
                } else if (ball.getSeq() > state.lastSeq) {
                    if (state.enqueue(json)) {
                        state.lastSeq = ball.getSeq();
                    }
                }
            }
        }
    }

    /** Enqueue other event types, such as chat and leaderboard, on the same ordered send queue. */
    public void broadcastEvent(String matchId, Map<String, ?> event) {
        final String json;
        try {
            json = mapper.writeValueAsString(event);
        } catch (Exception ex) {
            log.error("Cannot serialize WebSocket event for match {}", matchId, ex);
            return;
        }

        for (ClientState state : clients.values()) {
            if (!state.matchId.equals(matchId)) {
                continue;
            }
            synchronized (state) {
                if (!state.session.isOpen()) {
                    continue;
                }
                if (state.catchingUp) {
                    state.bufferEvent(json);
                } else {
                    state.enqueue(json);
                }
            }
        }
    }

    @Override
    protected void handlePongMessage(WebSocketSession session, PongMessage message) {
        ClientState state = clients.get(session.getId());
        if (state != null) {
            state.lastPong = System.currentTimeMillis();
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        ClientState state = clients.remove(session.getId());
        if (state != null) {
            state.stop();
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.debug("WebSocket transport error for {}", session.getId(), exception);
        try {
            session.close(CloseStatus.SERVER_ERROR);
        } catch (Exception closeException) {
            log.debug("Error closing failed WebSocket session {}", session.getId(), closeException);
        }
    }

    @Scheduled(fixedDelay = 25_000)
    public void heartbeat() {
        for (ClientState state : clients.values()) {
            if (!state.session.isOpen()) {
                continue;
            }
            try {
                synchronized (state.session) {
                    state.session.sendMessage(new PingMessage());
                }
            } catch (Exception ex) {
                log.debug("Heartbeat failed for WebSocket session {}", state.session.getId(), ex);
                state.closeSlow();
            }
        }
    }

    private String ballMessage(Ball ball) {
        try {
            return mapper.writeValueAsString(Map.of("type", "ball", "seq", ball.getSeq(), "ball", ball));
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to serialize ball sequence " + ball.getSeq(), ex);
        }
    }

    private static Map<String, String> query(URI uri) {
        Map<String, String> result = new HashMap<>();
        if (uri == null || uri.getRawQuery() == null || uri.getRawQuery().isBlank()) {
            return result;
        }
        for (String part : uri.getRawQuery().split("&")) {
            String[] pair = part.split("=", 2);
            String key = URLDecoder.decode(pair[0], StandardCharsets.UTF_8);
            String value = pair.length > 1 ? URLDecoder.decode(pair[1], StandardCharsets.UTF_8) : "";
            result.put(key, value);
        }
        return result;
    }

    private final class ClientState {
        private final WebSocketSession session;
        private final String matchId;
        private final ArrayBlockingQueue<String> sendQueue = new ArrayBlockingQueue<>(MAX_QUEUED);
        private final ArrayDeque<Ball> ballBuffer = new ArrayDeque<>();
        private final ArrayDeque<String> eventBuffer = new ArrayDeque<>();
        private final AtomicBoolean sending = new AtomicBoolean(false);
        private volatile boolean catchingUp = true;
        private volatile long lastSeq;
        @SuppressWarnings("unused")
        private volatile long lastPong = System.currentTimeMillis();

        private ClientState(WebSocketSession session, String matchId) {
            this.session = session;
            this.matchId = matchId;
        }

        /** Caller synchronizes on this ClientState. */
        private boolean enqueue(String json) {
            if (!sendQueue.offer(json)) {
                closeSlow();
                return false;
            }
            startSender();
            return true;
        }

        /** Caller synchronizes on this ClientState. */
        private void bufferBall(Ball ball) {
            if (ballBuffer.size() >= MAX_QUEUED) {
                closeSlow();
            } else {
                ballBuffer.addLast(ball);
            }
        }

        /** Caller synchronizes on this ClientState. */
        private void bufferEvent(String json) {
            if (eventBuffer.size() >= MAX_QUEUED) {
                closeSlow();
            } else {
                eventBuffer.addLast(json);
            }
        }

        private void startSender() {
            if (!sending.compareAndSet(false, true)) {
                return;
            }
            SENDER.execute(() -> {
                try {
                    String json;
                    while (session.isOpen() && (json = sendQueue.poll()) != null) {
                        synchronized (session) {
                            session.sendMessage(new TextMessage(json));
                        }
                    }
                } catch (Exception ex) {
                    log.debug("Unable to send queued WebSocket frame", ex);
                    closeSlow();
                } finally {
                    sending.set(false);
                    if (!sendQueue.isEmpty() && session.isOpen()) {
                        startSender();
                    }
                }
            });
        }

        private void closeSlow() {
            clients.remove(session.getId(), this);
            stop();
            try {
                if (session.isOpen()) {
                    session.close(CloseStatus.SESSION_NOT_RELIABLE);
                }
            } catch (Exception ex) {
                log.debug("Unable to close slow WebSocket session {}", session.getId(), ex);
            }
        }

        private void stop() {
            sendQueue.clear();
            ballBuffer.clear();
            eventBuffer.clear();
        }
    }

    private static final ExecutorService SENDER = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "krikbuzz-ws-sender");
        thread.setDaemon(true);
        return thread;
    });
}
