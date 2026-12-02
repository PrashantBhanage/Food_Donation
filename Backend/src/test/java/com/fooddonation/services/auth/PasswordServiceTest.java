package com.fooddonation.services.auth;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PasswordServiceTest {
    @Test
    void bcryptHashVerifiesOnlyOriginalPassword() {
        String hash = PasswordService.hash("StrongPassword!2026");
        assertNotEquals("StrongPassword!2026", hash);
        assertTrue(hash.startsWith("$2a$12$") || hash.startsWith("$2b$12$")
                || hash.startsWith("$2y$12$"));
        assertTrue(PasswordService.verify("StrongPassword!2026", hash));
        assertFalse(PasswordService.verify("WrongPassword!2026", hash));
    }
}
