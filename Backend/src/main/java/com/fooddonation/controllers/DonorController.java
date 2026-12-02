package com.fooddonation.controllers;

import com.fooddonation.middleware.AuthMiddleware;
import com.fooddonation.models.User;
import com.fooddonation.models.FoodDonation;
import com.fooddonation.services.DonorService;
import com.fooddonation.services.donor.DonorException;
import com.fooddonation.util.HttpJson;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.SQLException;

/** HTTP endpoints available to authenticated DONOR accounts only. */
public class DonorController implements HttpHandler {
    private static final String BASE_PATH = "/api/donor";
    private final DonorService donorService;

    public DonorController(DonorService donorService) {
        this.donorService = donorService;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        User donor = (User) exchange.getAttribute(AuthMiddleware.USER_ATTRIBUTE);
        if (donor == null) {
            HttpJson.sendError(exchange, 401, "Authentication is required");
            return;
        }

        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod().toUpperCase();
        String relativePath = path.startsWith(BASE_PATH) ? path.substring(BASE_PATH.length()) : path;
        if (relativePath.isEmpty()) relativePath = "/";

        boolean knownPath = relativePath.equals("/donations")
                || relativePath.equals("/history")
                || relativePath.matches("/donations/[0-9]+/requests")
                || relativePath.matches("/requests/[0-9]+/(accept|reject)");
        boolean allowedMethod = ("/donations".equals(relativePath)
                && ("GET".equals(method) || "POST".equals(method)))
                || ("/history".equals(relativePath) && "GET".equals(method))
                || (relativePath.matches("/donations/[0-9]+/requests") && "GET".equals(method))
                || (relativePath.matches("/requests/[0-9]+/(accept|reject)") && "POST".equals(method));
        if (knownPath && !allowedMethod) {
            exchange.getResponseHeaders().set("Allow", "/donations".equals(relativePath)
                    ? "GET, POST" : relativePath.equals("/history")
                    || relativePath.endsWith("/requests") ? "GET" : "POST");
            HttpJson.sendError(exchange, 405, "Method not allowed");
            return;
        }

        try {
            if ("POST".equals(method) && "/donations".equals(relativePath)) {
                DonationBody body = HttpJson.readBody(exchange, DonationBody.class);
                FoodDonation created = donorService.addDonation(donor.getUserId(), body.foodName,
                        body.foodCategory, body.quantity, body.preparedTime, body.expiryTime, body.location);
                HttpJson.send(exchange, 201, created);
                return;
            }
            if ("GET".equals(method) && "/donations".equals(relativePath)) {
                HttpJson.send(exchange, 200, donorService.listMyDonations(donor.getUserId()));
                return;
            }
            if ("GET".equals(method) && "/history".equals(relativePath)) {
                HttpJson.send(exchange, 200, donorService.listDonationHistory(donor.getUserId()));
                return;
            }

            String[] parts = relativePath.split("/");
            if ("GET".equals(method) && parts.length == 4
                    && "donations".equals(parts[1]) && "requests".equals(parts[3])) {
                long donationId = parseId(parts[2], "Donation ID");
                HttpJson.send(exchange, 200, donorService.viewRequests(donor.getUserId(), donationId));
                return;
            }
            if ("POST".equals(method) && parts.length == 4
                    && "requests".equals(parts[1])
                    && ("accept".equals(parts[3]) || "reject".equals(parts[3]))) {
                long requestId = parseId(parts[2], "Request ID");
                var result = "accept".equals(parts[3])
                        ? donorService.acceptRequest(donor.getUserId(), requestId)
                        : donorService.rejectRequest(donor.getUserId(), requestId);
                HttpJson.send(exchange, 200, result);
                return;
            }

            exchange.getResponseHeaders().set("Allow", "GET, POST");
            HttpJson.sendError(exchange, 404, "Donor endpoint not found");
        } catch (DonorException exception) {
            HttpJson.sendError(exchange, exception.getStatusCode(), exception.getMessage());
        } catch (IllegalArgumentException exception) {
            HttpJson.sendError(exchange, 400, exception.getMessage());
        } catch (SQLException exception) {
            System.err.println("Donor database operation failed: " + exception.getMessage());
            HttpJson.sendError(exchange, 503, "Donor service is temporarily unavailable");
        } catch (RuntimeException exception) {
            System.err.println("Donor request failed: " + exception.getMessage());
            HttpJson.sendError(exchange, 500, "Internal server error");
        }
    }

    private static long parseId(String value, String field) {
        try {
            long id = Long.parseLong(value);
            if (id <= 0) throw new NumberFormatException();
            return id;
        } catch (NumberFormatException exception) {
            throw DonorException.badRequest(field + " must be a positive integer");
        }
    }

    private static final class DonationBody {
        private String foodName;
        private String foodCategory;
        private BigDecimal quantity;
        private String preparedTime;
        private String expiryTime;
        private String location;
    }
}
