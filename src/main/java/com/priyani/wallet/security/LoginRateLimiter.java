package com.priyani.wallet.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Limits failed logins. Two independent counters over a sliding window:
 * per email (stops password guessing on one account) and per IP address (stops one client trying many accounts).
 * In memory, so it is per server instance; with several instances, move the counters to Redis or the database.
 * Trade-off: an attacker can lock a victim's login for the window by failing on purpose. Accepted for a wallet demo.
 */
public class LoginRateLimiter {

    private static final int CLEANUP_THRESHOLD = 10_000;

    private final int maxFailuresPerEmail;
    private final int maxFailuresPerIp;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Deque<Instant>> failures = new HashMap<>();

    public LoginRateLimiter(int maxFailuresPerEmail, int maxFailuresPerIp, Duration window, Clock clock) {
        this.maxFailuresPerEmail = maxFailuresPerEmail;
        this.maxFailuresPerIp = maxFailuresPerIp;
        this.window = window;
        this.clock = clock;
    }

    /** Seconds the caller must wait before trying again, or 0 if an attempt is allowed now. */
    public synchronized long retryAfterSeconds(String ip, String email) {
        return Math.max(
                waitFor(ipKey(ip), maxFailuresPerIp),
                waitFor(emailKey(email), maxFailuresPerEmail));
    }

    public synchronized void recordFailure(String ip, String email) {
        Instant now = clock.instant();
        failures.computeIfAbsent(ipKey(ip), k -> new ArrayDeque<>()).addLast(now);
        failures.computeIfAbsent(emailKey(email), k -> new ArrayDeque<>()).addLast(now);
        if (failures.size() > CLEANUP_THRESHOLD) {
            failures.values().forEach(this::prune);
            failures.values().removeIf(Deque::isEmpty);
        }
    }

    /** A correct password clears that account's counter (the IP counter keeps running). */
    public synchronized void recordSuccess(String email) {
        failures.remove(emailKey(email));
    }

    private long waitFor(String key, int max) {
        Deque<Instant> attempts = failures.get(key);
        if (attempts == null) {
            return 0;
        }
        prune(attempts);
        if (attempts.isEmpty()) {
            failures.remove(key);
            return 0;
        }
        if (attempts.size() < max) {
            return 0;
        }
        // Locked until the oldest counted failure falls out of the window.
        Duration remaining = Duration.between(clock.instant(), attempts.peekFirst().plus(window));
        long seconds = (remaining.toMillis() + 999) / 1000;
        return Math.max(seconds, 1);
    }

    private void prune(Deque<Instant> attempts) {
        Instant cutoff = clock.instant().minus(window);
        while (!attempts.isEmpty() && !attempts.peekFirst().isAfter(cutoff)) {
            attempts.removeFirst();
        }
    }

    private static String ipKey(String ip) {
        return "ip:" + (ip == null ? "unknown" : ip);
    }

    private static String emailKey(String email) {
        return "email:" + (email == null ? "" : email.trim().toLowerCase(Locale.ROOT));
    }
}
