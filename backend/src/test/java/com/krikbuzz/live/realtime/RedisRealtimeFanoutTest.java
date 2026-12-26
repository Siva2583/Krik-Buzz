package com.krikbuzz.live.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.ball.Ball;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedisRealtimeFanoutTest {
    @Test
    void publishesBallToTheSharedChannel() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        BallWebSocketHandler socket = mock(BallWebSocketHandler.class);
        when(redis.convertAndSend(eq(RedisRealtimeFanout.CHANNEL), anyString())).thenReturn(2L);
        RedisRealtimeFanout fanout = new RedisRealtimeFanout(redis, new ObjectMapper(), socket);
        Ball ball = new Ball("demo", 42, 3, 1, 4, 2, "Batter", "Bowler", 6, null, 0, true, false, null);

        fanout.ball(ball);

        var payload = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(redis).convertAndSend(eq(RedisRealtimeFanout.CHANNEL), payload.capture());
        var json = new ObjectMapper().readTree(payload.getValue());
        assertEquals("ball", json.path("kind").asText());
        assertEquals("demo", json.path("matchId").asText());
        assertEquals(42, json.path("ball").path("seq").asInt());
        verify(socket, never()).broadcastBall(ball);
    }

    @Test
    void fallsBackToLocalSocketsWhenNoRedisSubscriberIsReady() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        BallWebSocketHandler socket = mock(BallWebSocketHandler.class);
        when(redis.convertAndSend(eq(RedisRealtimeFanout.CHANNEL), anyString())).thenReturn(0L);
        RedisRealtimeFanout fanout = new RedisRealtimeFanout(redis, new ObjectMapper(), socket);
        Ball ball = new Ball("demo", 43, 3, 1, 4, 3, "Batter", "Bowler", 1, null, 0, true, false, null);

        fanout.ball(ball);

        verify(socket).broadcastBall(ball);
    }
}
