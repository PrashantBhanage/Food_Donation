package com.fooddonation.controllers;

import com.fooddonation.middleware.AuthMiddleware;
import com.fooddonation.models.User;
import com.fooddonation.services.AdminService;
import com.fooddonation.services.admin.AdminException;
import com.fooddonation.util.HttpJson;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Locale;

/** HTTP endpoints available to authenticated ADMIN accounts only. */
public class AdminController implements HttpHandler {
    private static final String BASE_PATH = "/api/admin";
    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        User admin = (User) exchange.getAttribute(AuthMiddleware.USER_ATTRIBUTE);
        if (admin == null) {
            HttpJson.sendError(exchange, 401, "Authentication is required");
            return;
        }

        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        String relativePath = path.startsWith(BASE_PATH) ? path.substring(BASE_PATH.length()) : path;
        if (relativePath.isEmpty()) relativePath = "/";

        boolean moderationPath = relativePath.matches("/users/[0-9]+/(block|unblock)");
        boolean knownPath = relativePath.equals("/dashboard")
                || relativePath.equals("/users")
                || relativePath.equals("/donations")
                || relativePath.equals("/requests")
                || relativePath.equals("/feedback")
                || moderationPath;
        boolean allowedMethod = (relativePath.equals("/dashboard")
                || relativePath.equals("/users")
                || relativePath.equals("/donations")
                || relativePath.equals("/requests")
                || relativePath.equals("/feedback")) && "GET".equals(method)
                || moderationPath && "POST".equals(method);
        if (knownPath && !allowedMethod) {
            exchange.getResponseHeaders().set("Allow", moderationPath ? "POST" : "GET");
            HttpJson.sendError(exchange, 405, "Method not allowed");
            return;
        }

        try {
            if ("GET".equals(method) && "/dashboard".equals(relativePath)) {
                HttpJson.send(exchange, 200, adminService.dashboard());
                return;
            }
            if ("GET".equals(method) && "/users".equals(relativePath)) {
                HttpJson.send(exchange, 200, adminService.listUsers(readRoleParameter(exchange)));
                return;
            }
            if ("GET".equals(method) && "/donations".equals(relativePath)) {
                HttpJson.send(exchange, 200, adminService.listDonations());
                return;
            }
            if ("GET".equals(method) && "/requests".equals(relativePath)) {
                HttpJson.send(exchange, 200, adminService.listRequests());
                return;
            }
            if ("GET".equals(method) && "/feedback".equals(relativePath)) {
                HttpJson.send(exchange, 200, adminService.listFeedback());
                return;
            }
            if ("POST".equals(method) && moderationPath) {
                String[] parts = relativePath.split("/");
                long userId = parseId(parts[2]);
                boolean blocked = "block".equals(parts[3]);
                HttpJson.send(exchange, 200,
                        adminService.setUserBlocked(admin.getUserId(), userId, blocked));
                return;
            }

            HttpJson.sendError(exchange, 404, "Admin endpoint not found");
        } catch (AdminException exception) {
            HttpJson.sendError(exchange, exception.getStatusCode(), exception.getMessage());
        } catch (IllegalArgumentException exception) {
            HttpJson.sendError(exchange, 400, exception.getMessage());
        } catch (SQLException exception) {
            System.err.println("Admin database operation failed: " + exception.getMessage());
            HttpJson.sendError(exchange, 503, "Admin service is temporarily unavailable");
        } catch (RuntimeException exception) {
            System.err.println("Admin request failed: " + exception.getMessage());
            HttpJson.sendError(exchange, 500, "Internal server error");
        }
    }

    private static String readRoleParameter(HttpExchange exchange) {
        String query = exchange.getRequestURI().getRawQuery();
        if (query == null || query.isBlank()) return null;
        String role = null;
        for (String item : query.split("&")) {
            String[] pair = item.split("=", 2);
            String key = URLDecoder.decode(pair[0], StandardCharsets.UTF_8);
            if ("role".equals(key)) {
                if (role != null) {
                    throw AdminException.badRequest("Only one role parameter is allowed");
                }
                role = pair.length == 2
                        ? URLDecoder.decode(pair[1], StandardCharsets.UTF_8) : "";
            }
        }
        return role;
    }

    private static long parseId(String value) {
        try {
            long id = Long.parseLong(value);
            if (id <= 0) throw new NumberFormatException();
            return id;
        } catch (NumberFormatException exception) {
            throw AdminException.badRequest("User ID must be a positive integer");
        }
    }
}
