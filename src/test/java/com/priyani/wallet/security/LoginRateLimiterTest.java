package com.priyani.wallet.security;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

/** Pure unit tests: no Spring, time is controlled by a fake clock. */
class LoginRateLimiterTest {

    static class TestClock extends Clock {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
        void advance(Duration d) { now = now.plus(d); }
    }

    private final TestClock clock = new TestClock();
    private final LoginRateLimiter limiter = new LoginRateLimiter(5, 20, Duration.ofMinutes(15), clock);

    private void fail(String ip, String email, int times) {
        for (int i = 0; i < times; i++) limiter.recordFailure(ip, email);
    }

    @Test
    void allowsAttemptsUntilTheLimitIsReached() {
        assertEquals(0, limiter.retryAfterSeconds("1.1.1.1", "a@x.com"));
        fail("1.1.1.1", "a@x.com", 4);
        assertEquals(0, limiter.retryAfterSeconds("1.1.1.1", "a@x.com"));
        fail("1.1.1.1", "a@x.com", 1);
        long wait = limiter.retryAfterSeconds("1.1.1.1", "a@x.com");
        assertTrue(wait > 0 && wait <= 900, "wait was " + wait);
    }

    @Test
    void emailLockAppliesFromAnyIpAndIgnoresCaseAndSpaces() {
        fail("1.1.1.1", "a@x.com", 5);
        assertTrue(limiter.retryAfterSeconds("9.9.9.9", "  A@X.com ") > 0);
        assertEquals(0, limiter.retryAfterSeconds("1.1.1.1", "other@x.com"));
    }

    @Test
    void unlocksWhenTheWindowHasPassed() {
        fail("1.1.1.1", "a@x.com", 5);
        clock.advance(Duration.ofMinutes(10));
        long wait = limiter.retryAfterSeconds("1.1.1.1", "a@x.com");
        assertTrue(wait > 0 && wait <= 300, "wait was " + wait);
        clock.advance(Duration.ofMinutes(5).plusSeconds(1));
        assertEquals(0, limiter.retryAfterSeconds("1.1.1.1", "a@x.com"));
    }

    @Test
    void successfulLoginResetsTheEmailCounter() {
        fail("2.2.2.2", "b@x.com", 4);
        limiter.recordSuccess("b@x.com");
        limiter.recordFailure("2.2.2.2", "b@x.com");
        assertEquals(0, limiter.retryAfterSeconds("2.2.2.2", "b@x.com"));
    }

    @Test
    void ipLimitBlocksManyDifferentAccountsFromOneClient() {
        for (int i = 0; i < 19; i++) limiter.recordFailure("3.3.3.3", "user" + i + "@x.com");
        assertEquals(0, limiter.retryAfterSeconds("3.3.3.3", "fresh@x.com"));
        limiter.recordFailure("3.3.3.3", "user19@x.com");
        assertTrue(limiter.retryAfterSeconds("3.3.3.3", "fresh@x.com") > 0);
        assertEquals(0, limiter.retryAfterSeconds("4.4.4.4", "fresh@x.com"));
    }

    @Test
    void nullInputsDoNotCrash() {
        assertEquals(0, limiter.retryAfterSeconds(null, null));
        limiter.recordFailure(null, null);
    }
}
