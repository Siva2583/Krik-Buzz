package com.krikbuzz.live.sim;

public interface SimulatorSchedulerLease {
    void runIfLeader(Runnable action);
}
