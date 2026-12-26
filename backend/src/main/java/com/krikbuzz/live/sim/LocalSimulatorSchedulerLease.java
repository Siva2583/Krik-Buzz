package com.krikbuzz.live.sim;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.redis.enabled", havingValue = "false", matchIfMissing = true)
public class LocalSimulatorSchedulerLease implements SimulatorSchedulerLease {
    @Override
    public void runIfLeader(Runnable action) {
        action.run();
    }
}
