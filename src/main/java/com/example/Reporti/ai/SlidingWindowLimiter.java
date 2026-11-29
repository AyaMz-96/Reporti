package com.example.Reporti.ai;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Allows at most {@code limit} actions per key (for example per IP address) in any 60 second window.
 * In memory only: good enough to stop one visitor from running up the Gemini bill, and it resets on restart.
 */
public final class SlidingWindowLimiter {

    private static final long WINDOW_MILLIS = 60_000;
    private static final int MAX_KEYS = 10_000;

    private final int limit;
    private final ConcurrentHashMap<String, Deque<Long>> hits = new ConcurrentHashMap<>();

    public SlidingWindowLimiter(int limit) {
        this.limit = Math.max(1, limit);
    }

    public boolean tryAcquire(String key, long nowMillis) {
        if (hits.size() > MAX_KEYS) {
            hits.clear();   // a flood of distinct keys must not grow memory without bound
        }
        Deque<Long> times = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (times) {
            while (!times.isEmpty() && nowMillis - times.peekFirst() >= WINDOW_MILLIS) {
                times.pollFirst();
            }
            if (times.size() >= limit) {
                return false;
            }
            times.addLast(nowMillis);
            return true;
        }
    }
}
