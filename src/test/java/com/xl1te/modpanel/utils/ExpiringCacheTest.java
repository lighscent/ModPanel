package com.xl1te.modpanel.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ExpiringCacheTest {

    @Test
    void missingKeyReturnsNull() {
        assertNull(new ExpiringCache<String, String>(60_000).get("absent"));
    }

    @Test
    void putThenGetReturnsTheValue() {
        ExpiringCache<String, Boolean> cache = new ExpiringCache<>(60_000);

        cache.put("ip", true);

        assertEquals(Boolean.TRUE, cache.get("ip"));
    }

    @Test
    void putOverwritesTheValue() {
        ExpiringCache<String, Boolean> cache = new ExpiringCache<>(60_000);
        cache.put("ip", true);

        cache.put("ip", false);

        assertEquals(Boolean.FALSE, cache.get("ip"));
    }

    @Test
    void invalidateRemovesOnlyThatKey() {
        ExpiringCache<String, Boolean> cache = new ExpiringCache<>(60_000);
        cache.put("first", true);
        cache.put("second", true);

        cache.invalidate("first");

        assertNull(cache.get("first"));
        assertEquals(Boolean.TRUE, cache.get("second"));
    }

    @Test
    void clearRemovesEverything() {
        ExpiringCache<String, Boolean> cache = new ExpiringCache<>(60_000);
        cache.put("first", true);
        cache.put("second", true);

        cache.clear();

        assertNull(cache.get("first"));
        assertNull(cache.get("second"));
    }

    @Test
    void expiredEntryReturnsNull() throws InterruptedException {
        ExpiringCache<String, Boolean> cache = new ExpiringCache<>(0);
        cache.put("ip", true);
        Thread.sleep(2);

        assertNull(cache.get("ip"));
        assertNull(cache.get("ip"), "l'entrée expirée est retirée du cache");
    }
}
