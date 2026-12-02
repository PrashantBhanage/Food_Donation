package com.fooddonation.models;

/** Represents feedback submitted by a registered user. */
public class Feedback {
    private long feedbackId;
    private long userId;
    private String message;
    private int rating;

    public Feedback() {
    }

    public Feedback(long feedbackId, long userId, String message, int rating) {
        this.feedbackId = feedbackId;
        this.userId = userId;
        this.message = message;
        this.rating = rating;
    }

    /** Constructor for new feedback whose database ID is generated on insert. */
    public Feedback(long userId, String message, int rating) {
        this(0L, userId, message, rating);
    }

    public long getFeedbackId() { return feedbackId; }
    public void setFeedbackId(long feedbackId) { this.feedbackId = feedbackId; }
    public long getUserId() { return userId; }
    public void setUserId(long userId) { this.userId = userId; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public int getRating() { return rating; }
    public void setRating(int rating) { this.rating = rating; }
}
