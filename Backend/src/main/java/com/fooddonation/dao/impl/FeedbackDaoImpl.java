package com.fooddonation.dao.impl;

import com.fooddonation.dao.FeedbackDao;
import com.fooddonation.models.Feedback;
import com.fooddonation.util.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** MySQL implementation of FeedbackDao. */
public class FeedbackDaoImpl implements FeedbackDao {
    @Override
    public long create(Connection connection, Feedback feedback) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "INSERT INTO feedback (user_id,message,rating) VALUES (?,?,?)";
        try (PreparedStatement statement =
                     connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, feedback.getUserId());
            statement.setString(2, feedback.getMessage());
            statement.setInt(3, feedback.getRating());
            statement.executeUpdate();
            return JdbcSupport.generatedId(statement);
        }
    }

    @Override
    public List<Feedback> findByUserId(Connection connection, long userId) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "SELECT feedback_id,user_id,message,rating FROM feedback "
                + "WHERE user_id=? ORDER BY feedback_id DESC";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userId);
            try (ResultSet results = statement.executeQuery()) {
                return mapAll(results);
            }
        }
    }

    @Override
    public List<Feedback> findAll(Connection connection) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "SELECT feedback_id,user_id,message,rating FROM feedback ORDER BY feedback_id DESC";
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet results = statement.executeQuery()) {
            return mapAll(results);
        }
    }

    private List<Feedback> mapAll(ResultSet results) throws SQLException {
        List<Feedback> feedbackList = new ArrayList<>();
        while (results.next()) {
            feedbackList.add(new Feedback(
                    results.getLong("feedback_id"),
                    results.getLong("user_id"),
                    results.getString("message"),
                    results.getInt("rating")
            ));
        }
        return feedbackList;
    }
}
