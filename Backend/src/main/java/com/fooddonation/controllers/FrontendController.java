package com.fooddonation.controllers;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/**
 * Serves the dependency-free browser application from the Frontend directory.
 * API contexts have longer path prefixes and continue to be handled by their
 * existing controllers.
 */
public final class FrontendController implements HttpHandler {
    private static final long MAX_ASSET_BYTES = 5 * 1024 * 1024;
    private static final Map<String, String> CONTENT_TYPES = Map.ofEntries(
            Map.entry(".html", "text/html; charset=UTF-8"),
            Map.entry(".css", "text/css; charset=UTF-8"),
            Map.entry(".js", "application/javascript; charset=UTF-8"),
            Map.entry(".json", "application/json; charset=UTF-8"),
            Map.entry(".svg", "image/svg+xml"),
            Map.entry(".png", "image/png"),
            Map.entry(".jpg", "image/jpeg"),
            Map.entry(".jpeg", "image/jpeg"),
            Map.entry(".webp", "image/webp"),
            Map.entry(".ico", "image/x-icon")
    );

    private final Path frontendRoot;

    public FrontendController(Path frontendRoot) throws IOException {
        this.frontendRoot = frontendRoot.toRealPath();
        if (!Files.isDirectory(this.frontendRoot)) {
            throw new IllegalArgumentException("Frontend path is not a directory: " + this.frontendRoot);
        }
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            exchange.getResponseHeaders().set("Allow", "GET, HEAD");
            sendText(exchange, 405, "Method not allowed");
            return;
        }

        String requestPath = exchange.getRequestURI().getPath();
        if (requestPath == null || requestPath.isBlank() || "/".equals(requestPath)) {
            requestPath = "/index.html";
        }
        if (!requestPath.startsWith("/") || requestPath.contains("\\")
                || requestPath.indexOf('\0') >= 0) {
            sendText(exchange, 404, "Not found");
            return;
        }

        final Path requestedFile;
        try {
            requestedFile = frontendRoot.resolve(requestPath.substring(1)).normalize();
        } catch (RuntimeException exception) {
            sendText(exchange, 404, "Not found");
            return;
        }

        if (!requestedFile.startsWith(frontendRoot)
                || !Files.isRegularFile(requestedFile)
                || containsHiddenSegment(frontendRoot.relativize(requestedFile))) {
            sendText(exchange, 404, "Not found");
            return;
        }

        // A lexical startsWith check does not stop a symlink inside Frontend from
        // pointing outside it. Resolve the real path before reading any bytes.
        final Path realFile;
        try {
            realFile = requestedFile.toRealPath();
        } catch (IOException exception) {
            sendText(exchange, 404, "Not found");
            return;
        }
        if (!realFile.startsWith(frontendRoot)
                || !Files.isRegularFile(realFile)
                || containsHiddenSegment(frontendRoot.relativize(realFile))) {
            sendText(exchange, 404, "Not found");
            return;
        }

        long size = Files.size(realFile);
        if (size > MAX_ASSET_BYTES) {
            sendText(exchange, 413, "Asset is too large");
            return;
        }

        String fileName = realFile.getFileName().toString();
        int extensionStart = fileName.lastIndexOf('.');
        String extension = extensionStart >= 0
                ? fileName.substring(extensionStart).toLowerCase(Locale.ROOT) : "";
        exchange.getResponseHeaders().set("Content-Type",
                CONTENT_TYPES.getOrDefault(extension, "application/octet-stream"));
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("Referrer-Policy", "strict-origin-when-cross-origin");
        exchange.getResponseHeaders().set("X-Frame-Options", "DENY");
        exchange.getResponseHeaders().set("Content-Security-Policy",
                "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; "
                        + "connect-src 'self'; form-action 'self'; object-src 'none'; "
                        + "base-uri 'self'; frame-ancestors 'none'");
        exchange.getResponseHeaders().set("Cache-Control",
                ".html".equals(extension) ? "no-store" : "public, max-age=300");

        if ("HEAD".equals(method)) {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
            return;
        }

        byte[] body = Files.readAllBytes(realFile);
        exchange.sendResponseHeaders(200, body.length);
        try (var output = exchange.getResponseBody()) {
            output.write(body);
        }
    }

    private static boolean containsHiddenSegment(Path relativePath) {
        for (Path segment : relativePath) {
            if (segment.toString().startsWith(".")) {
                return true;
            }
        }
        return false;
    }

    private static void sendText(HttpExchange exchange, int status, String message)
            throws IOException {
        byte[] body = message.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, body.length);
        try (var output = exchange.getResponseBody()) {
            output.write(body);
        }
    }
}
