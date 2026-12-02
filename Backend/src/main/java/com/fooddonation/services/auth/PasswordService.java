package com.fooddonation.services.auth;
import org.mindrot.jbcrypt.BCrypt;
/** BCrypt password hashing and verification. Never store plain-text passwords. */
public final class PasswordService {
    private static final int WORK_FACTOR = 12;
    private PasswordService() {}
    public static String hash(String password) {
        if (password == null || password.isBlank())
            throw new IllegalArgumentException("Password is required");
        return BCrypt.hashpw(password, BCrypt.gensalt(WORK_FACTOR));
    }
    public static boolean verify(String password, String hash) {
        if (password == null || hash == null || hash.isBlank()) return false;
        try { return BCrypt.checkpw(password, hash); }
        catch (IllegalArgumentException exception) { return false; }
    }
}
