package com.fooddonation.integration;

import com.fooddonation.dao.impl.UserDaoImpl;
import com.fooddonation.models.enums.UserRole;
import com.fooddonation.services.AuthService;
import com.fooddonation.util.DatabaseConnection;
import com.fooddonation.util.TokenService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "RUN_DB_INTEGRATION_TESTS", matches = "true")
class AuthServiceIntegrationTest {
    @Test
    void donorCanRegisterAndLoginWithBcryptPassword() throws Exception {
        UserDaoImpl userDao = new UserDaoImpl();
        TokenService tokenService = new TokenService();
        AuthService authService = new AuthService(DatabaseConnection::getConnection,
                userDao, tokenService);
        String email = "phase5-" + UUID.randomUUID() + "@example.test";

        var registration = authService.register("Integration Donor", email,
                "StrongPassword!2026", "9876543210", "Pune", "DONOR");
        assertEquals(UserRole.DONOR.name(), registration.user().role());
        assertEquals("Bearer", registration.tokenType());
        assertTrue(tokenService.findSession(registration.accessToken()).isPresent());

        var login = authService.login(email, "StrongPassword!2026");
        assertEquals(email, login.user().email());
        assertNotEquals(registration.accessToken(), login.accessToken());
    }

    @Test
    void blockedAccountCannotLogin() throws Exception {
        UserDaoImpl userDao = new UserDaoImpl();
        AuthService authService = new AuthService(DatabaseConnection::getConnection,
                userDao, new TokenService());
        String email = "blocked-" + UUID.randomUUID() + "@example.test";
        var registration = authService.register("Blocked Donor", email,
                "StrongPassword!2026", "9876543210", "Pune", "DONOR");

        try (Connection connection = DatabaseConnection.getConnection()) {
            userDao.updateBlockedStatus(connection, registration.user().userId(), true);
        }

        var error = assertThrows(com.fooddonation.services.auth.AuthException.class,
                () -> authService.login(email, "StrongPassword!2026"));
        assertEquals(403, error.getStatusCode());
    }
}
