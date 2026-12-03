package com.fooddonation.services.admin;

/** An admin workflow error that can be returned as an HTTP response. */
public class AdminException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final int statusCode;

    public AdminException(int statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public static AdminException badRequest(String message) {
        return new AdminException(400, message);
    }

    public static AdminException forbidden(String message) {
        return new AdminException(403, message);
    }

    public static AdminException notFound(String message) {
        return new AdminException(404, message);
    }
}
