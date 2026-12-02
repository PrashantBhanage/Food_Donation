package com.fooddonation.integration;

import com.fooddonation.dao.impl.CategoryDaoImpl;
import com.fooddonation.dao.impl.UserDaoImpl;
import com.fooddonation.models.enums.UserRole;
import com.fooddonation.util.DatabaseConnection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "RUN_DB_INTEGRATION_TESTS", matches = "true")
class DatabaseDaoIntegrationTest {
    @Test
    void readsSeededAdminAndFoodCategories() throws Exception {
        try (Connection connection = DatabaseConnection.getConnection()) {
            var admin = new UserDaoImpl().findByEmail(connection, "admin@fooddonation.local");
            assertTrue(admin.isPresent());
            assertEquals(UserRole.ADMIN, admin.get().getRole());

            var categories = new CategoryDaoImpl().findAll(connection);
            assertEquals(2, categories.size());
            assertTrue(categories.stream().anyMatch(c -> c.getCategoryName().equals("Veg")));
            assertTrue(categories.stream().anyMatch(c -> c.getCategoryName().equals("Non-veg")));
        }
    }
}
