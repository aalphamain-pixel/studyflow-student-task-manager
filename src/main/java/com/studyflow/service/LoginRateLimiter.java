package com.studyflow.service;

import org.springframework.stereotype.Component;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory login rate limiting: 5 failed attempts per email+IP locks
 * further attempts for 15 minutes. In-memory is acceptable for the current
 * single-instance deployment; it resets on restart (documented limitation).
 */
@Component
public class LoginRateLimiter {
    static final int MAX_FAILURES = 5;
    static final Duration LOCK = Duration.ofMinutes(15);

    private static final class Entry {
        int failures;
        Instant lockedUntil;
        Instant lastFailure = Instant.now();
    }

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    private String key(String email, String ip) {
        return (email == null ? "" : email.trim().toLowerCase()) + "|" + (ip == null ? "?" : ip);
    }

    /** Minutes remaining if locked, else 0. */
    public long lockedMinutesRemaining(String email, String ip) {
        Entry e = entries.get(key(email, ip));
        if (e == null || e.lockedUntil == null) return 0;
        long mins = Duration.between(Instant.now(), e.lockedUntil).toMinutes();
        if (mins <= 0) { entries.remove(key(email, ip)); return 0; }
        return Math.max(1, mins);
    }

    public void recordFailure(String email, String ip) {
        Entry e = entries.computeIfAbsent(key(email, ip), k -> new Entry());
        synchronized (e) {
            // Old failures (over the lock window) no longer count.
            if (Duration.between(e.lastFailure, Instant.now()).compareTo(LOCK) > 0
                    && (e.lockedUntil == null || Instant.now().isAfter(e.lockedUntil))) {
                e.failures = 0;
            }
            e.failures++;
            e.lastFailure = Instant.now();
            if (e.failures >= MAX_FAILURES) {
                e.lockedUntil = Instant.now().plus(LOCK);
            }
        }
        if (entries.size() > 10000) entries.clear(); // simple memory guard
    }

    public void recordSuccess(String email, String ip) {
        entries.remove(key(email, ip));
    }
}
