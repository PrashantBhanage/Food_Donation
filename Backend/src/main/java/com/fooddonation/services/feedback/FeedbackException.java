package com.fooddonation.services.feedback;

/** A feedback workflow error that can be returned as an HTTP response. */
public class FeedbackException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final int statusCode;

    public FeedbackException(int statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public static FeedbackException badRequest(String message) {
        return new FeedbackException(400, message);
    }
}
