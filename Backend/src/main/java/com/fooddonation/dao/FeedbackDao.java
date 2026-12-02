package com.fooddonation.dao;

import com.fooddonation.models.Feedback;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Database operations for user feedback. */
public interface FeedbackDao {
    long create(Connection connection, Feedback feedback) throws SQLException;
    List<Feedback> findByUserId(Connection connection, long userId) throws SQLException;
    List<Feedback> findAll(Connection connection) throws SQLException;
}
