package com.fooddonation.dao.impl;

import com.fooddonation.dao.CategoryDao;
import com.fooddonation.models.Category;
import com.fooddonation.util.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** MySQL implementation of CategoryDao. */
public class CategoryDaoImpl implements CategoryDao {
    @Override
    public List<Category> findAll(Connection connection) throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "SELECT category_id, category_name FROM categories ORDER BY category_id";
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet results = statement.executeQuery()) {
            List<Category> categories = new ArrayList<>();
            while (results.next()) {
                categories.add(map(results));
            }
            return categories;
        }
    }

    @Override
    public Optional<Category> findByName(Connection connection, String categoryName)
            throws SQLException {
        JdbcSupport.requireConnection(connection);
        String sql = "SELECT category_id, category_name FROM categories WHERE category_name=?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, categoryName);
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? Optional.of(map(results)) : Optional.empty();
            }
        }
    }

    private Category map(ResultSet results) throws SQLException {
        return new Category(results.getInt("category_id"), results.getString("category_name"));
    }
}
