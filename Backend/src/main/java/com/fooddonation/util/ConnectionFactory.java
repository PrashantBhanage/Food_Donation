package com.fooddonation.util;
import java.sql.Connection;
import java.sql.SQLException;
/** Supplies a new JDBC connection to a service or HTTP middleware. */
@FunctionalInterface
public interface ConnectionFactory {
    Connection getConnection() throws SQLException;
}
