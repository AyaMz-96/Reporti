package com.example.Reporti.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SlidingWindowLimiterTest {

    @Test
    void allowsTheLimitThenRefusesUntilTheWindowPasses() {
        SlidingWindowLimiter limiter = new SlidingWindowLimiter(3);
        long t = 1_000_000;

        assertTrue(limiter.tryAcquire("1.2.3.4", t));
        assertTrue(limiter.tryAcquire("1.2.3.4", t + 1000));
        assertTrue(limiter.tryAcquire("1.2.3.4", t + 2000));
        assertFalse(limiter.tryAcquire("1.2.3.4", t + 3000));

        // the first hit leaves the 60 s window
        assertTrue(limiter.tryAcquire("1.2.3.4", t + 60_000));
    }

    @Test
    void eachVisitorHasHisOwnAllowance() {
        SlidingWindowLimiter limiter = new SlidingWindowLimiter(1);

        assertTrue(limiter.tryAcquire("a", 0));
        assertFalse(limiter.tryAcquire("a", 1));
        assertTrue(limiter.tryAcquire("b", 1));
    }
}
