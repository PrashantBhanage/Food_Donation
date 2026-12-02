package com.fooddonation.controllers;

import com.fooddonation.middleware.AuthMiddleware;
import com.fooddonation.util.HttpJson;
import com.fooddonation.util.TokenService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.util.Map;

/** Revokes the current bearer token. */
public class AuthLogoutController implements HttpHandler {
    private final TokenService tokenService;
    public AuthLogoutController(TokenService tokenService) { this.tokenService = tokenService; }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        if (!"/api/auth/logout".equals(exchange.getRequestURI().getPath())) {
            HttpJson.sendError(exchange, 404, "Endpoint not found");
            return;
        }
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "POST");
            HttpJson.sendError(exchange, 405, "Method not allowed");
            return;
        }
        String token = (String) exchange.getAttribute(AuthMiddleware.TOKEN_ATTRIBUTE);
        tokenService.revoke(token);
        HttpJson.send(exchange, 200, Map.of("message", "Logged out successfully"));
    }
}
