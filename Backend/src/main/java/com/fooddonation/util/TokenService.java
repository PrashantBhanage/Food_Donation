package com.fooddonation.util;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Issues opaque bearer tokens with an eight-hour lifetime. Tokens are memory-only. */
public final class TokenService {
    private static final int TOKEN_BYTES = 32;
    private static final Duration DEFAULT_LIFETIME = Duration.ofHours(8);
    private final SecureRandom secureRandom = new SecureRandom();
    private final ConcurrentMap<String, Session> sessions = new ConcurrentHashMap<>();
    private final Duration lifetime;
    private final Clock clock;
    public TokenService() { this(DEFAULT_LIFETIME, Clock.systemUTC()); }
    public TokenService(Duration lifetime, Clock clock) {
        if (lifetime == null || lifetime.isZero() || lifetime.isNegative())
            throw new IllegalArgumentException("Token lifetime must be positive");
        if (clock == null) throw new IllegalArgumentException("Clock is required");
        this.lifetime = lifetime;
        this.clock = clock;
    }
    public String issue(long userId) {
        if (userId <= 0) throw new IllegalArgumentException("A valid user ID is required");
        removeExpiredSessions();
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.put(token, new Session(userId, clock.instant().plus(lifetime)));
        return token;
    }
    public Optional<Session> findSession(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        Session session = sessions.get(token);
        if (session == null) return Optional.empty();
        if (!clock.instant().isBefore(session.expiresAt())) {
            sessions.remove(token, session);
            return Optional.empty();
        }
        return Optional.of(session);
    }
    public boolean revoke(String token) {
        return token != null && sessions.remove(token) != null;
    }
    public long getLifetimeSeconds() { return lifetime.toSeconds(); }
    private void removeExpiredSessions() {
        Instant now = clock.instant();
        sessions.entrySet().removeIf(entry -> !now.isBefore(entry.getValue().expiresAt()));
    }
    public record Session(long userId, Instant expiresAt) {}
}
