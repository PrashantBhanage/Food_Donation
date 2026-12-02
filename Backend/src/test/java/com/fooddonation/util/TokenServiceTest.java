package com.fooddonation.util;

import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import static org.junit.jupiter.api.Assertions.*;

class TokenServiceTest {
    @Test
    void tokenCanBeResolvedAndRevoked() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-02T12:00:00Z"));
        TokenService service = new TokenService(Duration.ofHours(1), clock);
        String token = service.issue(42L);
        assertEquals(42L, service.findSession(token).orElseThrow().userId());
        assertTrue(service.revoke(token));
        assertTrue(service.findSession(token).isEmpty());
    }
    @Test
    void expiredTokenCannotBeResolved() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-02T12:00:00Z"));
        TokenService service = new TokenService(Duration.ofMinutes(5), clock);
        String token = service.issue(9L);
        clock.advance(Duration.ofMinutes(6));
        assertTrue(service.findSession(token).isEmpty());
    }
    @Test
    void rejectsInvalidUserIds() {
        assertThrows(IllegalArgumentException.class, () -> new TokenService().issue(0L));
    }
    private static final class MutableClock extends Clock {
        private Instant instant;
        private MutableClock(Instant instant) { this.instant = instant; }
        void advance(Duration duration) { instant = instant.plus(duration); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return instant; }
    }
}
