package com.xl1te.modpanel.utils;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GsonProviderTest {

    @Test
    void instantIsSerialisedAsIsoString() {
        String json = GsonProvider.get().toJson(Map.of("at", Instant.parse("2026-01-02T03:04:05Z")));

        assertTrue(json.contains("\"at\":\"2026-01-02T03:04:05Z\""), json);
    }

    @Test
    void localDateTimeIsSerialisedAsIsoString() {
        String json = GsonProvider.get().toJson(Map.of("at", LocalDateTime.of(2026, 1, 2, 3, 4, 5)));

        assertTrue(json.contains("\"at\":\"2026-01-02T03:04:05\""), json);
    }

    @Test
    void datesRoundTripThroughDeserialisation() {
        LocalDateTime dateTime = LocalDateTime.of(2026, 5, 6, 7, 8, 9);
        JsonObject json = GsonProvider.get().toJsonTree(Map.of("at", dateTime)).getAsJsonObject();

        LocalDateTime parsed = GsonProvider.get().fromJson(json.get("at"), LocalDateTime.class);

        assertEquals(dateTime, parsed);
    }

    @Test
    void htmlCharactersAreNotEscaped() {
        String json = GsonProvider.get().toJson(Map.of("name", "<b>Alice & Bob</b>"));

        assertTrue(json.contains("<b>Alice & Bob</b>"), json);
        assertFalse(json.contains("\\u003c"), json);
    }
}
