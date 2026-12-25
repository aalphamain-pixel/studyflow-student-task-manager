package com.studyflow.service;

import org.springframework.stereotype.Component;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AI OCR usage cap: max 5 OCR attempts per user per day (in-memory,
 * resets on restart / next day). Protects the owner's Gemini quota.
 * OCR is never promised free — usage counts against the Gemini API
 * quota/billing of the configured key; no paid billing is enabled by code.
 */
@Component
public class OcrUsageLimiter {
    static final int MAX_PER_DAY = 5;
    private final Map<String, Integer> counts = new ConcurrentHashMap<>();

    private String key(Long userId) { return userId + "|" + LocalDate.now(); }

    /** True if this attempt is allowed (and counts it). */
    public boolean tryAcquire(Long userId) {
        String k = key(userId);
        int now = counts.merge(k, 1, Integer::sum);
        if (now > MAX_PER_DAY) {
            counts.merge(k, -1, Integer::sum);
            return false;
        }
        if (counts.size() > 10000) counts.clear();
        return true;
    }

    public int remaining(Long userId) {
        return Math.max(0, MAX_PER_DAY - counts.getOrDefault(key(userId), 0));
    }
}
