package com.fooddonation.services.auth;

import com.fooddonation.dao.UserDao;
import com.fooddonation.services.AuthService;
import com.fooddonation.util.TokenService;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AuthServiceValidationTest {
    private AuthService service() {
        return new AuthService(() -> {
            throw new AssertionError("Validation must happen before opening a database connection");
        }, (UserDao) null, new TokenService());
    }
    @Test
    void publicRegistrationCannotCreateAdmin() {
        AuthException error = assertThrows(AuthException.class, () -> service().register(
                "Test Admin", "admin@example.test", "StrongPassword!2026",
                "9876543210", "Pune", "ADMIN"));
        assertEquals(403, error.getStatusCode());
    }
    @Test
    void registrationRejectsShortPasswordsBeforeDatabaseAccess() {
        AuthException error = assertThrows(AuthException.class, () -> service().register(
                "Test Donor", "donor@example.test", "short",
                "9876543210", "Pune", "DONOR"));
        assertEquals(400, error.getStatusCode());
    }
    @Test
    void registrationRejectsInvalidEmailBeforeDatabaseAccess() {
        AuthException error = assertThrows(AuthException.class, () -> service().register(
                "Test Donor", "not-an-email", "StrongPassword!2026",
                "9876543210", "Pune", "DONOR"));
        assertEquals(400, error.getStatusCode());
    }
}
