package com.fooddonation.util;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpJsonTest {
    @Test
    void serializesAndDeserializesLocalDateTimeAsIsoText() {
        TimestampPayload payload = new TimestampPayload(
                LocalDateTime.parse("2026-12-03T10:15:30"),
                LocalDateTime.parse("2026-12-03T14:45:00"));

        String json = HttpJson.toJson(payload);

        assertTrue(json.contains("\"preparedTime\":\"2026-12-03T10:15:30\""));
        assertTrue(json.contains("\"expiryTime\":\"2026-12-03T14:45\""));

        TimestampPayload parsed = HttpJson.fromJson(json, TimestampPayload.class);
        assertEquals(payload, parsed);
    }

    @Test
    void preservesNullLocalDateTimeValues() {
        TimestampPayload payload = new TimestampPayload(null, null);

        String json = HttpJson.toJson(payload);
        TimestampPayload parsed = HttpJson.fromJson(json, TimestampPayload.class);

        assertEquals(payload, parsed);
    }

    private record TimestampPayload(LocalDateTime preparedTime, LocalDateTime expiryTime) { }
}
