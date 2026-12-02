package com.fooddonation.controllers;

import com.fooddonation.middleware.AuthMiddleware;
import com.fooddonation.models.User;
import com.fooddonation.services.auth.UserProfile;
import com.fooddonation.util.HttpJson;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;

/** Returns the currently authenticated user's safe profile. */
public class AuthMeController implements HttpHandler {
    @Override
    public void handle(HttpExchange exchange) throws IOException {
        if (!"/api/auth/me".equals(exchange.getRequestURI().getPath())) {
            HttpJson.sendError(exchange, 404, "Endpoint not found");
            return;
        }
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "GET");
            HttpJson.sendError(exchange, 405, "Method not allowed");
            return;
        }
        User user = (User) exchange.getAttribute(AuthMiddleware.USER_ATTRIBUTE);
        if (user == null) {
            HttpJson.sendError(exchange, 401, "Authentication is required");
            return;
        }
        HttpJson.send(exchange, 200, UserProfile.from(user));
    }
}
