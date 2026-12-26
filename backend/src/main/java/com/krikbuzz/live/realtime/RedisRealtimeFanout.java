package com.krikbuzz.live.realtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.ball.Ball;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "app.redis.enabled", havingValue = "true")
public class RedisRealtimeFanout implements RealtimeFanout {
    private static final Logger log = LoggerFactory.getLogger(RedisRealtimeFanout.class);
    public static final String CHANNEL = "krikbuzz:realtime";
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final BallWebSocketHandler localSocket;

    public RedisRealtimeFanout(StringRedisTemplate redis, ObjectMapper mapper, BallWebSocketHandler localSocket) {
        this.redis = redis;
        this.mapper = mapper;
        this.localSocket = localSocket;
    }

    @Override
    public void ball(Ball ball) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("kind", "ball");
        message.put("matchId", ball.getMatchId());
        message.put("ball", ball);
        if (!publish(message)) localSocket.broadcastBall(ball);
    }

    @Override
    public void event(String matchId, Map<String, ?> event) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("kind", "event");
        message.put("matchId", matchId);
        message.put("event", event);
        if (!publish(message)) localSocket.broadcastEvent(matchId, event);
    }

    private boolean publish(Map<String, Object> message) {
        try {
            Long subscribers = redis.convertAndSend(CHANNEL, mapper.writeValueAsString(message));
            return subscribers != null && subscribers > 0;
        } catch (Exception exception) {
            log.error("Redis realtime publish failed; falling back to this instance", exception);
            return false;
        }
    }
}
