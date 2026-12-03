package com.fooddonation.dao;

import com.fooddonation.models.User;
import com.fooddonation.models.enums.UserRole;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** Database operations for users. Implementations use PreparedStatement. */
public interface UserDao {
    long create(Connection connection, User user) throws SQLException;
    Optional<User> findById(Connection connection, long userId) throws SQLException;
    Optional<User> findByIdForUpdate(Connection connection, long userId) throws SQLException;
    Optional<User> findByEmail(Connection connection, String email) throws SQLException;
    List<User> findAll(Connection connection) throws SQLException;
    List<User> findByRole(Connection connection, UserRole role) throws SQLException;
    int updateBlockedStatus(Connection connection, long userId, boolean blocked) throws SQLException;
}
