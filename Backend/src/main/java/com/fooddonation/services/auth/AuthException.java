package com.fooddonation.services.auth;
/** An authentication or registration error with an HTTP-safe status code. */
public class AuthException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final int statusCode;
    public AuthException(int statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }
    public int getStatusCode() { return statusCode; }
    public static AuthException badRequest(String message) { return new AuthException(400, message); }
    public static AuthException unauthorized(String message) { return new AuthException(401, message); }
    public static AuthException forbidden(String message) { return new AuthException(403, message); }
    public static AuthException conflict(String message) { return new AuthException(409, message); }
}
