package com.xl1te.modpanel.web.auth;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoginRateLimiterTest {

    private static final long WINDOW_SECONDS = 300;
    private static final int MAX_ATTEMPTS = 3;

    @Test
    void disabledLimiterNeverBlocks() {
        LoginRateLimiter limiter = new LoginRateLimiter(false, 1, WINDOW_SECONDS);

        for (int i = 0; i < 10; i++) {
            limiter.recordFailure("1.2.3.4\0alice");
        }

        assertFalse(limiter.isBlocked("1.2.3.4\0alice"));
        assertEquals(0, limiter.retryAfterSeconds("1.2.3.4\0alice"));
    }

    @Test
    void belowThresholdIsNotBlocked() {
        LoginRateLimiter limiter = new LoginRateLimiter(true, MAX_ATTEMPTS, WINDOW_SECONDS);

        limiter.recordFailure("key");
        limiter.recordFailure("key");

        assertFalse(limiter.isBlocked("key"));
    }

    @Test
    void reachesThresholdAfterMaxAttempts() {
        LoginRateLimiter limiter = new LoginRateLimiter(true, MAX_ATTEMPTS, WINDOW_SECONDS);

        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            limiter.recordFailure("key");
        }

        assertTrue(limiter.isBlocked("key"));
        long retryAfter = limiter.retryAfterSeconds("key");
        assertTrue(retryAfter >= 1 && retryAfter <= WINDOW_SECONDS, "retryAfter=" + retryAfter);
    }

    @Test
    void resetClearsFailures() {
        LoginRateLimiter limiter = new LoginRateLimiter(true, 1, WINDOW_SECONDS);
        limiter.recordFailure("key");
        assertTrue(limiter.isBlocked("key"));

        limiter.reset("key");

        assertFalse(limiter.isBlocked("key"));
        assertEquals(0, limiter.retryAfterSeconds("key"));
    }

    @Test
    void windowExpiryUnblocks() {
        LoginRateLimiter limiter = new LoginRateLimiter(true, 1, 0);

        limiter.recordFailure("key");

        assertFalse(limiter.isBlocked("key"));
    }

    @Test
    void differentIpsAndUsersAreIndependent() {
        LoginRateLimiter limiter = new LoginRateLimiter(true, 2, WINDOW_SECONDS);
        limiter.recordFailure("1.2.3.4\0alice");
        limiter.recordFailure("1.2.3.4\0alice");

        assertTrue(limiter.isBlocked("1.2.3.4\0alice"));
        assertFalse(limiter.isBlocked("1.2.3.5\0alice"));
        assertFalse(limiter.isBlocked("1.2.3.4\0bob"));
    }
}
