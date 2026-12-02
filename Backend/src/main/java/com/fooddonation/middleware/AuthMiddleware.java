package com.fooddonation.middleware;

import com.fooddonation.dao.UserDao;
import com.fooddonation.models.User;
import com.fooddonation.models.enums.UserRole;
import com.fooddonation.util.ConnectionFactory;
import com.fooddonation.util.HttpJson;
import com.fooddonation.util.TokenService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Set;

/** Validates bearer tokens, reloads account state, and enforces allowed roles. */
public class AuthMiddleware implements HttpHandler {
    public static final String USER_ATTRIBUTE = "authenticatedUser";
    public static final String TOKEN_ATTRIBUTE = "authenticatedToken";
    private final TokenService tokenService;
    private final UserDao userDao;
    private final ConnectionFactory connectionFactory;
    private final Set<UserRole> allowedRoles;
    private final HttpHandler next;

    public AuthMiddleware(TokenService tokenService, UserDao userDao, ConnectionFactory connectionFactory,
                          Set<UserRole> allowedRoles, HttpHandler next) {
        this.tokenService = tokenService;
        this.userDao = userDao;
        this.connectionFactory = connectionFactory;
        this.allowedRoles = Set.copyOf(allowedRoles);
        this.next = next;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String token = readBearerToken(exchange);
        if (token == null) {
            HttpJson.sendError(exchange, 401, "A valid Bearer token is required");
            return;
        }
        var session = tokenService.findSession(token);
        if (session.isEmpty()) {
            HttpJson.sendError(exchange, 401, "Token is invalid or expired");
            return;
        }

        final User user;
        try (Connection connection = connectionFactory.getConnection()) {
            var found = userDao.findById(connection, session.get().userId());
            if (found.isEmpty()) {
                tokenService.revoke(token);
                HttpJson.sendError(exchange, 401, "Account no longer exists");
                return;
            }
            user = found.get();
        } catch (SQLException exception) {
            System.err.println("Authentication check failed: " + exception.getMessage());
            HttpJson.sendError(exchange, 503, "Authentication service is temporarily unavailable");
            return;
        }

        if (user.isBlocked()) {
            tokenService.revoke(token);
            HttpJson.sendError(exchange, 403, "This account has been blocked");
            return;
        }
        if (!allowedRoles.contains(user.getRole())) {
            HttpJson.sendError(exchange, 403, "Your account role cannot access this endpoint");
            return;
        }
        exchange.setAttribute(USER_ATTRIBUTE, user);
        exchange.setAttribute(TOKEN_ATTRIBUTE, token);
        next.handle(exchange);
    }

    private String readBearerToken(HttpExchange exchange) {
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        if (header == null || header.length() < 7
                || !header.regionMatches(true, 0, "Bearer ", 0, 7)) return null;
        String token = header.substring(7).trim();
        return token.isEmpty() || token.contains(" ") ? null : token;
    }
}
