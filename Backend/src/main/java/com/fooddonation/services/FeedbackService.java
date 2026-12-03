package com.fooddonation.services;

import com.fooddonation.dao.FeedbackDao;
import com.fooddonation.models.Feedback;
import com.fooddonation.services.feedback.FeedbackException;
import com.fooddonation.util.ConnectionFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Feedback submission and user-scoped feedback history. */
public class FeedbackService {
    private static final int MAX_MESSAGE_LENGTH = 2000;

    private final ConnectionFactory connectionFactory;
    private final FeedbackDao feedbackDao;

    public FeedbackService(ConnectionFactory connectionFactory, FeedbackDao feedbackDao) {
        this.connectionFactory = connectionFactory;
        this.feedbackDao = feedbackDao;
    }

    /** Creates feedback for the authenticated user; the caller cannot supply a different user ID. */
    public Feedback submitFeedback(long userId, String message, Integer rating) throws SQLException {
        if (userId <= 0) {
            throw FeedbackException.badRequest("A valid authenticated user is required");
        }
        String cleanMessage = validateMessage(message);
        int cleanRating = validateRating(rating);

        try (Connection connection = connectionFactory.getConnection()) {
            Feedback feedback = new Feedback(userId, cleanMessage, cleanRating);
            long feedbackId = feedbackDao.create(connection, feedback);
            feedback.setFeedbackId(feedbackId);
            return feedback;
        }
    }

    /** Returns only feedback rows belonging to the authenticated user. */
    public List<Feedback> listMyFeedback(long userId) throws SQLException {
        if (userId <= 0) {
            throw FeedbackException.badRequest("A valid authenticated user is required");
        }
        try (Connection connection = connectionFactory.getConnection()) {
            return feedbackDao.findByUserId(connection, userId);
        }
    }

    private static String validateMessage(String message) {
        if (message == null) {
            throw FeedbackException.badRequest("Feedback message is required");
        }
        String cleanMessage = message.trim();
        if (cleanMessage.isEmpty() || cleanMessage.length() > MAX_MESSAGE_LENGTH) {
            throw FeedbackException.badRequest(
                    "Feedback message must contain 1 to " + MAX_MESSAGE_LENGTH + " characters");
        }
        return cleanMessage;
    }

    private static int validateRating(Integer rating) {
        if (rating == null || rating < 1 || rating > 5) {
            throw FeedbackException.badRequest("Rating must be an integer from 1 to 5");
        }
        return rating;
    }
}
