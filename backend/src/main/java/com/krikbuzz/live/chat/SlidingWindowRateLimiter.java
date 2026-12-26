package com.krikbuzz.live.chat;
import org.springframework.stereotype.Component;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.concurrent.ConcurrentLinkedDeque;
@Component
public class SlidingWindowRateLimiter {
 private static final int LIMIT=5;private static final long WINDOW_MS=10_000;
 private final ConcurrentHashMap<Long,ConcurrentLinkedDeque<Long>> events=new ConcurrentHashMap<>();
 private final LongSupplier clock;
 public SlidingWindowRateLimiter(){this(System::currentTimeMillis);}
 SlidingWindowRateLimiter(LongSupplier clock){this.clock=clock;}
 public boolean allow(Long userId){long now=clock.getAsLong();var q=events.computeIfAbsent(userId,k->new ConcurrentLinkedDeque<>());
  synchronized(q){while(!q.isEmpty()&&now-q.peekFirst()>=WINDOW_MS)q.pollFirst();if(q.size()>=LIMIT)return false;q.addLast(now);return true;}
 }
}
