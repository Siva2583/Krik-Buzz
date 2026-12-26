package com.krikbuzz.live.realtime;

import com.krikbuzz.live.ball.Ball;
import java.util.Map;

public interface RealtimeFanout {
    void ball(Ball ball);
    void event(String matchId, Map<String, ?> event);
}
