package com.xl1te.modpanel.web.auth;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConnectionLimiterTest {

    @Test
    void disabledLimiterNeverBans() {
        ConnectionLimiter limiter = new ConnectionLimiter(false, 1, 60, 60, 2);

        for (int i = 0; i < 50; i++) {
            assertDoesNotThrow(() -> limiter.checkConnection("10.0.0.1"));
        }
    }

    @Test
    void allowsRequestsBelowTheThreshold() {
        ConnectionLimiter limiter = new ConnectionLimiter(true, 3, 60, 60, 2);

        assertDoesNotThrow(() -> limiter.checkConnection("10.0.0.1"));
        assertDoesNotThrow(() -> limiter.checkConnection("10.0.0.1"));
    }

    @Test
    void bansTemporarilyOnceThresholdIsReached() {
        ConnectionLimiter limiter = new ConnectionLimiter(true, 2, 60, 60, 5);

        limiter.checkConnection("10.0.0.1");

        IPBanException ban = assertThrows(IPBanException.class, () -> limiter.checkConnection("10.0.0.1"));
        assertFalse(ban.isPermanent());
        assertTrue(ban.getMessage().contains("temporarily banned"));

        IPBanException stillBanned = assertThrows(IPBanException.class, () -> limiter.checkConnection("10.0.0.1"));
        assertFalse(stillBanned.isPermanent());
        assertTrue(stillBanned.getMessage().contains("retry after"));
    }

    @Test
    void escalatesToPermanentBanAfterConfiguredBans() {
        ConnectionLimiter limiter = new ConnectionLimiter(true, 2, 60, 0, 2);
        String ip = "10.0.0.7";

        assertDoesNotThrow(() -> limiter.checkConnection(ip)); // 1re fenêtre, 1re requête
        IPBanException firstBan = assertThrows(IPBanException.class, () -> limiter.checkConnection(ip));
        assertFalse(firstBan.isPermanent());

        assertDoesNotThrow(() -> limiter.checkConnection(ip)); // le ban de durée 0 est expiré
        IPBanException secondBan = assertThrows(IPBanException.class, () -> limiter.checkConnection(ip));
        assertTrue(secondBan.isPermanent());
        assertTrue(secondBan.getMessage().contains("permanently banned"));

        IPBanException later = assertThrows(IPBanException.class, () -> limiter.checkConnection(ip));
        assertTrue(later.isPermanent());
    }

    @Test
    void elapsedWindowResetsTheFailureCounter() {
        ConnectionLimiter limiter = new ConnectionLimiter(true, 2, 0, 60, 5);

        for (int i = 0; i < 10; i++) {
            assertDoesNotThrow(() -> limiter.checkConnection("10.0.0.3"));
        }
    }

    @Test
    void banningOneIpDoesNotAffectAnother() {
        ConnectionLimiter limiter = new ConnectionLimiter(true, 2, 60, 60, 5);
        limiter.checkConnection("10.0.0.1");
        assertThrows(IPBanException.class, () -> limiter.checkConnection("10.0.0.1"));

        assertDoesNotThrow(() -> limiter.checkConnection("10.0.0.2"));
    }

    @Test
    void concurrentRequestsAdmitExactlyTheAllowedCount() throws InterruptedException {
        int threads = 8;
        int callsPerThread = 12;
        int maxAttempts = 10;
        ConnectionLimiter limiter = new ConnectionLimiter(true, maxAttempts, 60, 60, 10_000);
        AtomicInteger accepted = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        ExecutorService pool = Executors.newFixedThreadPool(threads);

        for (int t = 0; t < threads; t++) {
            pool.submit(() -> {
                try {
                    start.await();
                    for (int i = 0; i < callsPerThread; i++) {
                        try {
                            limiter.checkConnection("10.9.9.9");
                            accepted.incrementAndGet();
                        } catch (IPBanException e) {
                            rejected.incrementAndGet();
                        }
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }

        start.countDown();
        assertTrue(done.await(10, TimeUnit.SECONDS));
        pool.shutdownNow();

        assertEquals(maxAttempts - 1, accepted.get());
        assertEquals(threads * callsPerThread - (maxAttempts - 1), rejected.get());
    }
}
