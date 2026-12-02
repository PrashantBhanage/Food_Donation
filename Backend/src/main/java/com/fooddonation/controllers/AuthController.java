package com.fooddonation.controllers;

import com.fooddonation.services.AuthService;
import com.fooddonation.services.auth.AuthException;
import com.fooddonation.services.auth.AuthResponse;
import com.fooddonation.util.HttpJson;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.sql.SQLException;

/** Public registration and login endpoints. */
public class AuthController implements HttpHandler {
    private final AuthService authService;
    public AuthController(AuthService authService) { this.authService = authService; }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "POST");
            HttpJson.sendError(exchange, 405, "Method not allowed");
            return;
        }
        try {
            if ("/api/auth/register".equals(path)) {
                RegistrationBody body = HttpJson.readBody(exchange, RegistrationBody.class);
                AuthResponse response = authService.register(body.name, body.email, body.password,
                        body.phone, body.address, body.role);
                HttpJson.send(exchange, 201, response);
                return;
            }
            if ("/api/auth/login".equals(path)) {
                LoginBody body = HttpJson.readBody(exchange, LoginBody.class);
                HttpJson.send(exchange, 200, authService.login(body.email, body.password));
                return;
            }
            HttpJson.sendError(exchange, 404, "Endpoint not found");
        } catch (AuthException exception) {
            HttpJson.sendError(exchange, exception.getStatusCode(), exception.getMessage());
        } catch (IllegalArgumentException exception) {
            HttpJson.sendError(exchange, 400, exception.getMessage());
        } catch (SQLException exception) {
            System.err.println("Authentication database operation failed: " + exception.getMessage());
            HttpJson.sendError(exchange, 503, "Authentication service is temporarily unavailable");
        } catch (RuntimeException exception) {
            System.err.println("Authentication request failed: " + exception.getMessage());
            HttpJson.sendError(exchange, 500, "Internal server error");
        }
    }

    private static final class RegistrationBody {
        private String name, email, password, phone, address, role;
    }
    private static final class LoginBody {
        private String email, password;
    }
}
