package com.krikbuzz.live.realtime;

import com.fasterxml.jackson.core.type.TypeReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.ball.Ball;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "app.redis.enabled", havingValue = "true")
public class RedisRealtimeSubscriber implements MessageListener {
    private static final Logger log = LoggerFactory.getLogger(RedisRealtimeSubscriber.class);
    private final ObjectMapper mapper;
    private final BallWebSocketHandler socket;

    public RedisRealtimeSubscriber(ObjectMapper mapper, BallWebSocketHandler socket) {
        this.mapper = mapper;
        this.socket = socket;
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            JsonNode root = mapper.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
            String matchId = root.path("matchId").asText();
            if (matchId.isBlank()) return;
            if ("ball".equals(root.path("kind").asText())) {
                JsonNode node = root.path("ball");
                Ball ball = new Ball(matchId, node.path("seq").asLong(), node.path("cycle").asInt(), node.path("innings").asInt(), node.path("overNo").asInt(), node.path("legalBallNo").asInt(), node.path("batter").asText(), node.path("bowler").asText(), node.path("runsBat").asInt(), node.hasNonNull("extraType") ? node.path("extraType").asText() : null, node.path("extraRuns").asInt(), node.path("isLegal").asBoolean(), node.path("isWicket").asBoolean(), node.hasNonNull("wicketType") ? node.path("wicketType").asText() : null);
                if (node.hasNonNull("commentary")) ball.setCommentary(node.path("commentary").asText());
                socket.broadcastBall(ball);
            } else if ("event".equals(root.path("kind").asText())) {
                Map<String, Object> event = mapper.convertValue(root.path("event"), new TypeReference<>() {});
                socket.broadcastEvent(matchId, event);
            }
        } catch (Exception exception) {
            log.error("Unable to process Redis realtime event", exception);
        }
    }
}
