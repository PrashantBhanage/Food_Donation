package com.fooddonation.services.receiver;

/** A receiver workflow error that can be returned as an HTTP response. */
public class ReceiverException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final int statusCode;

    public ReceiverException(int statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public static ReceiverException badRequest(String message) {
        return new ReceiverException(400, message);
    }

    public static ReceiverException notFound(String message) {
        return new ReceiverException(404, message);
    }

    public static ReceiverException conflict(String message) {
        return new ReceiverException(409, message);
    }
}
