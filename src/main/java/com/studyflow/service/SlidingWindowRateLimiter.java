package com.studyflow.service;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simple in-memory sliding-window rate limiter, following the existing
 * LoginRateLimiter / OcrUsageLimiter pattern. StudyFlow runs as a single
 * Render instance, so in-memory counting is enough for now; counts reset
 * when the server restarts (documented limitation — a restart only ever
 * makes the limits briefly more lenient, never stricter for real users).
 *
 * Each key (for example "register|1.2.3.4") keeps the timestamps of its
 * recent allowed actions. An action is allowed only if fewer than the
 * limit happened inside the window.
 */
@Component
public class SlidingWindowRateLimiter {

    private final Map<String, Deque<Instant>> hits = new ConcurrentHashMap<>();

    /**
     * True if this action is allowed (and counts it). False if the key has
     * already reached {@code max} actions inside {@code window}.
     */
    public boolean tryAcquire(String key, int max, Duration window) {
        if (max <= 0) return false;
        Instant now = Instant.now();
        Instant cutoff = now.minus(window);
        Deque<Instant> deque = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (deque) {
            while (!deque.isEmpty() && deque.peekFirst().isBefore(cutoff)) {
                deque.pollFirst();
            }
            if (deque.size() >= max) {
                return false;
            }
            deque.addLast(now);
        }
        if (hits.size() > 10000) {
            // Simple memory guard, same style as LoginRateLimiter: drop
            // keys whose window has fully expired.
            hits.entrySet().removeIf(e -> {
                synchronized (e.getValue()) {
                    return e.getValue().isEmpty()
                            || e.getValue().peekLast().isBefore(cutoff);
                }
            });
        }
        return true;
    }

    /** Forget all counts. Used by tests so limits do not leak between them. */
    public void clear() {
        hits.clear();
    }
}
