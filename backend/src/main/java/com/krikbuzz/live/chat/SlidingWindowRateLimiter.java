package com.krikbuzz.live.chat;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.function.LongSupplier;

@Component
public class SlidingWindowRateLimiter {
    private static final int LIMIT = 5;
    private static final long WINDOW_MS = 10_000;
    private static final DefaultRedisScript<Long> SCRIPT = new DefaultRedisScript<>(
            "redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', ARGV[1]-ARGV[2]); local count=redis.call('ZCARD', KEYS[1]); if count >= tonumber(ARGV[3]) then return 0 end; redis.call('ZADD', KEYS[1], ARGV[1], ARGV[4]); redis.call('PEXPIRE', KEYS[1], ARGV[2]*2); return 1",
            Long.class);
    private final ConcurrentHashMap<Long, ConcurrentLinkedDeque<Long>> events = new ConcurrentHashMap<>();
    private final LongSupplier clock;
    private final StringRedisTemplate redis;
    private final boolean redisEnabled;

    @Autowired
    public SlidingWindowRateLimiter(@Value("${app.redis.enabled:false}") boolean redisEnabled, ObjectProvider<StringRedisTemplate> redisProvider) {
        this(redisEnabled, redisProvider.getIfAvailable(), System::currentTimeMillis);
    }

    SlidingWindowRateLimiter() {
        this(System::currentTimeMillis);
    }

    SlidingWindowRateLimiter(LongSupplier clock) {
        this(false, null, clock);
    }

    private SlidingWindowRateLimiter(boolean redisEnabled, StringRedisTemplate redis, LongSupplier clock) {
        this.redisEnabled = redisEnabled;
        this.redis = redis;
        this.clock = clock;
    }

    public boolean allow(Long userId) {
        long now = clock.getAsLong();
        if (redisEnabled) {
            if (redis == null) throw new IllegalStateException("Redis is enabled but its template is unavailable");
            Long allowed = redis.execute(SCRIPT, List.of("krikbuzz:chat:rate:" + userId), Long.toString(now), Long.toString(WINDOW_MS), Integer.toString(LIMIT), now + ":" + UUID.randomUUID());
            return Long.valueOf(1).equals(allowed);
        }
        ConcurrentLinkedDeque<Long> queue = events.computeIfAbsent(userId, key -> new ConcurrentLinkedDeque<>());
        synchronized (queue) {
            while (!queue.isEmpty() && now - queue.peekFirst() >= WINDOW_MS) queue.pollFirst();
            if (queue.size() >= LIMIT) return false;
            queue.addLast(now);
            return true;
        }
    }
}
