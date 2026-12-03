package com.fooddonation.dao.impl;

import com.fooddonation.dao.UserDao;
import com.fooddonation.models.User;
import com.fooddonation.models.enums.UserRole;
import com.fooddonation.util.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** MySQL implementation of UserDao. All SQL is parameterized. */
public class UserDaoImpl implements UserDao {
    private static final String COLUMNS =
            "user_id, name, email, password_hash, phone, address, role, is_blocked";

    @Override
    public long create(Connection connection, User user) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "INSERT INTO users (name,email,password_hash,phone,address,role,is_blocked) "
                + "VALUES (?,?,?,?,?,?,?)";
        try (PreparedStatement statement =
                     connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, user.getName());
            statement.setString(2, user.getEmail());
            statement.setString(3, user.getPasswordHash());
            statement.setString(4, user.getPhone());
            statement.setString(5, user.getAddress());
            statement.setString(6, user.getRole().name());
            statement.setBoolean(7, user.isBlocked());
            statement.executeUpdate();
            return JdbcSupport.generatedId(statement);
        }
    }

    @Override
    public Optional<User> findById(Connection connection, long userId) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "SELECT " + COLUMNS + " FROM users WHERE user_id=?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userId);
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? Optional.of(map(results)) : Optional.empty();
            }
        }
    }

    @Override
    public Optional<User> findByIdForUpdate(Connection connection, long userId) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "SELECT " + COLUMNS + " FROM users WHERE user_id=? FOR UPDATE";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userId);
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? Optional.of(map(results)) : Optional.empty();
            }
        }
    }

    @Override
    public Optional<User> findByEmail(Connection connection, String email) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "SELECT " + COLUMNS + " FROM users WHERE email=?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, email);
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? Optional.of(map(results)) : Optional.empty();
            }
        }
    }

    @Override
    public List<User> findAll(Connection connection) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "SELECT " + COLUMNS + " FROM users ORDER BY user_id";
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet results = statement.executeQuery()) {
            List<User> users = new ArrayList<>();
            while (results.next()) {
                users.add(map(results));
            }
            return users;
        }
    }

    @Override
    public List<User> findByRole(Connection connection, UserRole role) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "SELECT " + COLUMNS + " FROM users WHERE role=? ORDER BY user_id";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, role.name());
            try (ResultSet results = statement.executeQuery()) {
                List<User> users = new ArrayList<>();
                while (results.next()) {
                    users.add(map(results));
                }
                return users;
            }
        }
    }

    @Override
    public int updateBlockedStatus(Connection connection, long userId, boolean blocked)
            throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "UPDATE users SET is_blocked=? WHERE user_id=?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setBoolean(1, blocked);
            statement.setLong(2, userId);
            return statement.executeUpdate();
        }
    }

    private User map(ResultSet results) throws SQLException {
        return new User(
                results.getLong("user_id"),
                results.getString("name"),
                results.getString("email"),
                results.getString("password_hash"),
                results.getString("phone"),
                results.getString("address"),
                UserRole.valueOf(results.getString("role")),
                results.getBoolean("is_blocked")
        );
    }
}
