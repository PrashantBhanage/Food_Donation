package com.fooddonation.services.donor;

/** A donor workflow error that can be returned as an HTTP response. */
public class DonorException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final int statusCode;

    public DonorException(int statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }

    public int getStatusCode() { return statusCode; }
    public static DonorException badRequest(String message) { return new DonorException(400, message); }
    public static DonorException forbidden(String message) { return new DonorException(403, message); }
    public static DonorException notFound(String message) { return new DonorException(404, message); }
    public static DonorException conflict(String message) { return new DonorException(409, message); }
}
