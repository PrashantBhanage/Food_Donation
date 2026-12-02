package com.fooddonation.dao;

import com.fooddonation.models.Category;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** Read operations for the category reference table. */
public interface CategoryDao {
    List<Category> findAll(Connection connection) throws SQLException;
    Optional<Category> findByName(Connection connection, String categoryName) throws SQLException;
}
