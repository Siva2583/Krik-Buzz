package com.krikbuzz.live.realtime;

import com.krikbuzz.live.ball.Ball;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "app.redis.enabled", havingValue = "false", matchIfMissing = true)
public class LocalRealtimeFanout implements RealtimeFanout {
    private final BallWebSocketHandler socket;

    public LocalRealtimeFanout(BallWebSocketHandler socket) {
        this.socket = socket;
    }

    @Override
    public void ball(Ball ball) {
        socket.broadcastBall(ball);
    }

    @Override
    public void event(String matchId, Map<String, ?> event) {
        socket.broadcastEvent(matchId, event);
    }
}
