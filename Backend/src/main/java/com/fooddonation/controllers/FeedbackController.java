package com.fooddonation.controllers;

import com.fooddonation.middleware.AuthMiddleware;
import com.fooddonation.models.Feedback;
import com.fooddonation.models.User;
import com.fooddonation.services.FeedbackService;
import com.fooddonation.services.feedback.FeedbackException;
import com.fooddonation.util.HttpJson;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.sql.SQLException;

/** Authenticated DONOR and RECEIVER feedback endpoints. */
public class FeedbackController implements HttpHandler {
    private static final String BASE_PATH = "/api/feedback";
    private final FeedbackService feedbackService;

    public FeedbackController(FeedbackService feedbackService) {
        this.feedbackService = feedbackService;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        User user = (User) exchange.getAttribute(AuthMiddleware.USER_ATTRIBUTE);
        if (user == null) {
            HttpJson.sendError(exchange, 401, "Authentication is required");
            return;
        }

        String path = exchange.getRequestURI().getPath();
        String relativePath = path.startsWith(BASE_PATH) ? path.substring(BASE_PATH.length()) : path;
        String method = exchange.getRequestMethod().toUpperCase();

        boolean rootPath = relativePath.isEmpty() || "/".equals(relativePath);
        boolean knownPath = rootPath || "/mine".equals(relativePath);
        boolean allowedMethod = (rootPath && "POST".equals(method))
                || ("/mine".equals(relativePath) && "GET".equals(method));
        if (knownPath && !allowedMethod) {
            exchange.getResponseHeaders().set("Allow", rootPath ? "POST" : "GET");
            HttpJson.sendError(exchange, 405, "Method not allowed");
            return;
        }

        try {
            if (rootPath && "POST".equals(method)) {
                FeedbackBody body = HttpJson.readBody(exchange, FeedbackBody.class);
                Feedback created = feedbackService.submitFeedback(
                        user.getUserId(), body.message, body.rating);
                HttpJson.send(exchange, 201, created);
                return;
            }
            if ("/mine".equals(relativePath) && "GET".equals(method)) {
                HttpJson.send(exchange, 200, feedbackService.listMyFeedback(user.getUserId()));
                return;
            }
            HttpJson.sendError(exchange, 404, "Feedback endpoint not found");
        } catch (FeedbackException exception) {
            HttpJson.sendError(exchange, exception.getStatusCode(), exception.getMessage());
        } catch (IllegalArgumentException exception) {
            HttpJson.sendError(exchange, 400, exception.getMessage());
        } catch (SQLException exception) {
            System.err.println("Feedback database operation failed: " + exception.getMessage());
            HttpJson.sendError(exchange, 503, "Feedback service is temporarily unavailable");
        } catch (RuntimeException exception) {
            System.err.println("Feedback request failed: " + exception.getMessage());
            HttpJson.sendError(exchange, 500, "Internal server error");
        }
    }

    private static final class FeedbackBody {
        private String message;
        private Integer rating;
    }
}
