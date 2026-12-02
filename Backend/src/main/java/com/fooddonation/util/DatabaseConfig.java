package com.fooddonation.util;

/**
 * Reads MySQL connection settings from environment variables.
 * Credentials are deliberately not stored in source control.
 */
public final class DatabaseConfig {
    private static final String DEFAULT_URL =
            "jdbc:mysql://localhost:3306/food_donation?useSSL=false&serverTimezone=UTC";

    private DatabaseConfig() {
        // Utility class.
    }

    public static String getUrl() {
        return valueOrDefault("DB_URL", DEFAULT_URL);
    }

    public static String getUsername() {
        return valueOrDefault("DB_USERNAME", "root");
    }

    public static String getPassword() {
        return valueOrDefault("DB_PASSWORD", "");
    }

    private static String valueOrDefault(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null ? defaultValue : value;
    }
}
