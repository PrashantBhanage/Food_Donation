package com.fooddonation.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Map;

/** Small JSON and HTTP response helpers for the built-in HttpServer. */
public final class HttpJson {
    private static final Gson GSON = new GsonBuilder()
            .registerTypeAdapter(LocalDateTime.class, new LocalDateTimeTypeAdapter())
            .create();
    private static final int MAX_BODY_BYTES = 16 * 1024;

    private HttpJson() {}

    public static <T> T readBody(HttpExchange exchange, Class<T> type) throws IOException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null
                || !contentType.toLowerCase(Locale.ROOT).startsWith("application/json")) {
            throw new IllegalArgumentException("Content-Type must be application/json");
        }

        final byte[] bytes;
        try (var body = exchange.getRequestBody()) {
            bytes = body.readNBytes(MAX_BODY_BYTES + 1);
        }
        if (bytes.length > MAX_BODY_BYTES) {
            throw new IllegalArgumentException("Request body is too large");
        }

        try {
            T parsed = fromJson(new String(bytes, StandardCharsets.UTF_8), type);
            if (parsed == null) {
                throw new IllegalArgumentException("A JSON request body is required");
            }
            return parsed;
        } catch (JsonParseException exception) {
            throw new IllegalArgumentException("Request body contains invalid JSON");
        }
    }

    public static void send(HttpExchange exchange, int statusCode, Object body) throws IOException {
        byte[] response = toJson(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(statusCode, response.length);
        try (var output = exchange.getResponseBody()) {
            output.write(response);
        }
    }

    public static void sendError(HttpExchange exchange, int statusCode, String message)
            throws IOException {
        send(exchange, statusCode, Map.of("status", "error", "message", message));
    }

    static String toJson(Object body) {
        return GSON.toJson(body);
    }

    static <T> T fromJson(String json, Class<T> type) {
        return GSON.fromJson(json, type);
    }

    /** Keeps Java time values in an explicit ISO-8601 local date-time JSON representation. */
    private static final class LocalDateTimeTypeAdapter extends TypeAdapter<LocalDateTime> {
        @Override
        public void write(JsonWriter output, LocalDateTime value) throws IOException {
            if (value == null) {
                output.nullValue();
            } else {
                output.value(value.toString());
            }
        }

        @Override
        public LocalDateTime read(JsonReader input) throws IOException {
            if (input.peek() == JsonToken.NULL) {
                input.nextNull();
                return null;
            }
            return LocalDateTime.parse(input.nextString());
        }
    }
}
