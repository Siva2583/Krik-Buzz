package com.krikbuzz.live.sim;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

@Component
public class MatchLockRegistry {
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>("if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) else return 0 end", Long.class);
    private final ConcurrentHashMap<String, MatchLock> locks = new ConcurrentHashMap<>();
    private final StringRedisTemplate redis;
    private final boolean redisEnabled;

    @Autowired
    public MatchLockRegistry(@Value("${app.redis.enabled:false}") boolean redisEnabled, ObjectProvider<StringRedisTemplate> provider) {
        this.redisEnabled = redisEnabled;
        this.redis = provider.getIfAvailable();
    }

    public Lock lockFor(String matchId) {
        return locks.computeIfAbsent(matchId, key -> new MatchLock("krikbuzz:match-lock:" + key));
    }

    public void releaseAfterTransaction(Lock lock) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) { lock.unlock(); }
        });
        else lock.unlock();
    }

    private final class MatchLock implements Lock {
        private final String key;
        private final ReentrantLock local = new ReentrantLock();
        private final ThreadLocal<String> token = new ThreadLocal<>();

        private MatchLock(String key) { this.key = key; }

        @Override
        public void lock() {
            local.lock();
            if (!redisEnabled || local.getHoldCount() > 1) return;
            try {
                if (!acquire(10, TimeUnit.SECONDS)) {
                    local.unlock();
                    throw new IllegalStateException("Timed out waiting for the shared match lock");
                }
            } catch (InterruptedException exception) {
                local.unlock();
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for the shared match lock", exception);
            } catch (RuntimeException exception) {
                if (local.isHeldByCurrentThread()) local.unlock();
                throw exception;
            }
        }

        @Override
        public void lockInterruptibly() throws InterruptedException {
            local.lockInterruptibly();
            if (!redisEnabled || local.getHoldCount() > 1) return;
            try {
                if (!acquire(10, TimeUnit.SECONDS)) {
                    local.unlock();
                    throw new IllegalStateException("Timed out waiting for the shared match lock");
                }
            } catch (InterruptedException exception) {
                local.unlock();
                throw exception;
            } catch (RuntimeException exception) {
                if (local.isHeldByCurrentThread()) local.unlock();
                throw exception;
            }
        }

        @Override
        public boolean tryLock() {
            if (!local.tryLock()) return false;
            if (!redisEnabled || local.getHoldCount() > 1) return true;
            try {
                if (acquire(0, TimeUnit.MILLISECONDS)) return true;
                local.unlock();
                return false;
            } catch (InterruptedException exception) {
                local.unlock();
                Thread.currentThread().interrupt();
                return false;
            } catch (RuntimeException exception) {
                local.unlock();
                throw exception;
            }
        }

        @Override
        public boolean tryLock(long time, TimeUnit unit) throws InterruptedException {
            if (!local.tryLock(time, unit)) return false;
            if (!redisEnabled || local.getHoldCount() > 1) return true;
            try {
                if (acquire(time, unit)) return true;
                local.unlock();
                return false;
            } catch (InterruptedException exception) {
                local.unlock();
                throw exception;
            } catch (RuntimeException exception) {
                local.unlock();
                throw exception;
            }
        }

        @Override
        public void unlock() {
            try {
                if (redisEnabled && local.getHoldCount() == 1) {
                    String current = token.get();
                    try {
                        if (current != null && redis != null) redis.execute(RELEASE, List.of(key), current);
                    } finally {
                        token.remove();
                    }
                }
            } finally {
                local.unlock();
            }
        }

        @Override
        public Condition newCondition() {
            return local.newCondition();
        }

        private boolean acquire(long timeout, TimeUnit unit) throws InterruptedException {
            if (redis == null) throw new IllegalStateException("Redis is enabled but unavailable");
            long end = System.nanoTime() + unit.toNanos(timeout);
            do {
                String candidate = java.util.UUID.randomUUID().toString();
                Boolean success = redis.opsForValue().setIfAbsent(key, candidate, java.time.Duration.ofSeconds(60));
                if (Boolean.TRUE.equals(success)) {
                    token.set(candidate);
                    return true;
                }
                if (timeout == 0 || System.nanoTime() >= end) return false;
                Thread.sleep(20);
            } while (true);
        }
    }
}
