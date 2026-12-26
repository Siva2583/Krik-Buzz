package com.krikbuzz.live.sim;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "app.redis.enabled", havingValue = "true")
public class RedisSimulatorSchedulerLease implements SimulatorSchedulerLease {
    private static final Logger log = LoggerFactory.getLogger(RedisSimulatorSchedulerLease.class);
    private static final String KEY = "krikbuzz:simulator:leader";
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>("if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) else return 0 end", Long.class);
    private final StringRedisTemplate redis;

    public RedisSimulatorSchedulerLease(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void runIfLeader(Runnable action) {
        String token = UUID.randomUUID().toString();
        try {
            Boolean acquired = redis.opsForValue().setIfAbsent(KEY, token, Duration.ofSeconds(20));
            if (!Boolean.TRUE.equals(acquired)) return;
            try {
                action.run();
            } finally {
                redis.execute(RELEASE, List.of(KEY), token);
            }
        } catch (RuntimeException exception) {
            log.error("Redis simulator lease failed; this node skipped the scheduled ball", exception);
        }
    }
}
