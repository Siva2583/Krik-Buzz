package com.krikbuzz.live.chat;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class SlidingWindowRateLimiterTest {
 @Test void allowsFiveMessagesThenRejectsSixthWithinWindow(){var limiter=new SlidingWindowRateLimiter();long user=812371L;for(int i=0;i<5;i++)assertTrue(limiter.allow(user));assertFalse(limiter.allow(user));}
 @Test void separateUsersHaveIndependentWindows(){var limiter=new SlidingWindowRateLimiter();long a=812372L,b=812373L;for(int i=0;i<5;i++)assertTrue(limiter.allow(a));assertFalse(limiter.allow(a));assertTrue(limiter.allow(b));}
 @Test void expiresEntriesAtTenSecondBoundary(){long[] now={1000L};var limiter=new SlidingWindowRateLimiter(()->now[0]);for(int i=0;i<5;i++)assertTrue(limiter.allow(812374L));assertFalse(limiter.allow(812374L));now[0]+=10_000;assertTrue(limiter.allow(812374L));}
}
