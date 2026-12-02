package com.fooddonation.util;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** Shared JDBC helpers. DAO methods never close their caller-owned Connection. */
public final class JdbcSupport {
    private JdbcSupport() {
    }

    public static void requireConnection(Connection connection) throws SQLException {
        if (connection == null || connection.isClosed()) {
            throw new SQLException("An open JDBC connection is required");
        }
    }

    public static long generatedId(PreparedStatement statement) throws SQLException {
        try (ResultSet keys = statement.getGeneratedKeys()) {
            if (keys.next()) {
                return keys.getLong(1);
            }
        }
        throw new SQLException("Insert completed but no generated key was returned");
    }
}
