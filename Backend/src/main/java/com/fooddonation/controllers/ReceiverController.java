package com.fooddonation.controllers;

import com.fooddonation.middleware.AuthMiddleware;
import com.fooddonation.models.User;
import com.fooddonation.services.ReceiverService;
import com.fooddonation.services.receiver.ReceiverException;
import com.fooddonation.util.HttpJson;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Locale;

/** HTTP endpoints available to authenticated RECEIVER accounts only. */
public class ReceiverController implements HttpHandler {
    private static final String BASE_PATH = "/api/receiver";
    private final ReceiverService receiverService;

    public ReceiverController(ReceiverService receiverService) {
        this.receiverService = receiverService;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        User receiver = (User) exchange.getAttribute(AuthMiddleware.USER_ATTRIBUTE);
        if (receiver == null) {
            HttpJson.sendError(exchange, 401, "Authentication is required");
            return;
        }

        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        String relativePath = path.startsWith(BASE_PATH) ? path.substring(BASE_PATH.length()) : path;
        if (relativePath.isEmpty()) relativePath = "/";

        boolean knownPath = relativePath.equals("/donations")
                || relativePath.equals("/donations/search")
                || relativePath.equals("/requests")
                || relativePath.matches("/requests/[0-9]+");
        boolean allowedMethod = (relativePath.equals("/donations")
                && "GET".equals(method))
                || (relativePath.equals("/donations/search") && "GET".equals(method))
                || (relativePath.equals("/requests")
                && ("GET".equals(method) || "POST".equals(method)))
                || (relativePath.matches("/requests/[0-9]+") && "GET".equals(method));
        if (knownPath && !allowedMethod) {
            exchange.getResponseHeaders().set("Allow", relativePath.equals("/requests")
                    ? "GET, POST" : "GET");
            HttpJson.sendError(exchange, 405, "Method not allowed");
            return;
        }

        try {
            if ("GET".equals(method) && "/donations".equals(relativePath)) {
                HttpJson.send(exchange, 200, receiverService.listAvailableDonations());
                return;
            }
            if ("GET".equals(method) && "/donations/search".equals(relativePath)) {
                HttpJson.send(exchange, 200,
                        receiverService.searchAvailableDonations(readLocationParameter(exchange)));
                return;
            }
            if ("POST".equals(method) && "/requests".equals(relativePath)) {
                RequestBody body = HttpJson.readBody(exchange, RequestBody.class);
                if (body.donationId == null) {
                    throw ReceiverException.badRequest("donationId is required");
                }
                HttpJson.send(exchange, 201,
                        receiverService.createRequest(receiver.getUserId(), body.donationId));
                return;
            }
            if ("GET".equals(method) && "/requests".equals(relativePath)) {
                HttpJson.send(exchange, 200, receiverService.listMyRequests(receiver.getUserId()));
                return;
            }
            if ("GET".equals(method) && relativePath.matches("/requests/[0-9]+")) {
                String requestId = relativePath.substring("/requests/".length());
                HttpJson.send(exchange, 200, receiverService.getMyRequest(
                        receiver.getUserId(), parseId(requestId, "Request ID")));
                return;
            }

            HttpJson.sendError(exchange, 404, "Receiver endpoint not found");
        } catch (ReceiverException exception) {
            HttpJson.sendError(exchange, exception.getStatusCode(), exception.getMessage());
        } catch (IllegalArgumentException exception) {
            HttpJson.sendError(exchange, 400, exception.getMessage());
        } catch (SQLException exception) {
            System.err.println("Receiver database operation failed: " + exception.getMessage());
            HttpJson.sendError(exchange, 503, "Receiver service is temporarily unavailable");
        } catch (RuntimeException exception) {
            System.err.println("Receiver request failed: " + exception.getMessage());
            HttpJson.sendError(exchange, 500, "Internal server error");
        }
    }

    private static String readLocationParameter(HttpExchange exchange) {
        String query = exchange.getRequestURI().getRawQuery();
        if (query == null || query.isBlank()) return null;
        String location = null;
        for (String item : query.split("&")) {
            String[] pair = item.split("=", 2);
            String key = URLDecoder.decode(pair[0], StandardCharsets.UTF_8);
            if ("location".equals(key)) {
                if (location != null) {
                    throw ReceiverException.badRequest("Only one location parameter is allowed");
                }
                location = pair.length == 2
                        ? URLDecoder.decode(pair[1], StandardCharsets.UTF_8) : "";
            }
        }
        return location;
    }

    private static long parseId(String value, String field) {
        try {
            long id = Long.parseLong(value);
            if (id <= 0) throw new NumberFormatException();
            return id;
        } catch (NumberFormatException exception) {
            throw ReceiverException.badRequest(field + " must be a positive integer");
        }
    }

    private static final class RequestBody {
        private Long donationId;
    }
}
