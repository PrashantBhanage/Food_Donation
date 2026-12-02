package com.fooddonation.services;

import com.fooddonation.dao.UserDao;
import com.fooddonation.models.User;
import com.fooddonation.models.enums.UserRole;
import com.fooddonation.services.auth.AuthException;
import com.fooddonation.services.auth.AuthResponse;
import com.fooddonation.services.auth.PasswordService;
import com.fooddonation.services.auth.UserProfile;
import com.fooddonation.util.ConnectionFactory;
import com.fooddonation.util.TokenService;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** Registration and login use cases. Database connections are scoped to each operation. */
public class AuthService {
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "^[A-Z0-9.!#$%&'*+/=?^_{|}~-]+@[A-Z0-9](?:[A-Z0-9-]{0,61}[A-Z0-9])?"
                    + "(?:\\.[A-Z0-9](?:[A-Z0-9-]{0,61}[A-Z0-9])?)+$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PHONE_PATTERN = Pattern.compile("^[0-9+()\\-\\s]{7,20}$");
    private final ConnectionFactory connectionFactory;
    private final UserDao userDao;
    private final TokenService tokenService;

    public AuthService(ConnectionFactory connectionFactory, UserDao userDao, TokenService tokenService) {
        this.connectionFactory = connectionFactory;
        this.userDao = userDao;
        this.tokenService = tokenService;
    }

    public AuthResponse register(String name, String email, String password,
                                 String phone, String address, String requestedRole) throws SQLException {
        String validName = requiredText(name, "Name", 2, 100);
        String validEmail = normalizeEmail(email);
        validatePassword(password);
        String validPhone = validatePhone(phone);
        String validAddress = requiredText(address, "Address", 2, 255);
        UserRole role = parsePublicRole(requestedRole);
        String passwordHash = PasswordService.hash(password);
        User user = new User(validName, validEmail, passwordHash, validPhone, validAddress, role);

        try (Connection connection = connectionFactory.getConnection()) {
            long userId = userDao.create(connection, user);
            User created = new User(userId, validName, validEmail, passwordHash,
                    validPhone, validAddress, role, false);
            return createAuthResponse(created);
        } catch (SQLException exception) {
            if ("23000".equals(exception.getSQLState()))
                throw AuthException.conflict("An account with this email already exists");
            throw exception;
        }
    }

    public AuthResponse login(String email, String password) throws SQLException {
        String validEmail = normalizeEmail(email);
        if (password == null || password.isEmpty())
            throw AuthException.badRequest("Password is required");
        try (Connection connection = connectionFactory.getConnection()) {
            Optional<User> matching = userDao.findByEmail(connection, validEmail);
            if (matching.isEmpty() || !PasswordService.verify(password, matching.get().getPasswordHash()))
                throw AuthException.unauthorized("Invalid email or password");
            User user = matching.get();
            if (user.isBlocked()) throw AuthException.forbidden("This account has been blocked");
            return createAuthResponse(user);
        }
    }

    private AuthResponse createAuthResponse(User user) {
        String token = tokenService.issue(user.getUserId());
        return new AuthResponse(token, "Bearer", tokenService.getLifetimeSeconds(), UserProfile.from(user));
    }

    private static UserRole parsePublicRole(String requestedRole) {
        if (requestedRole == null || requestedRole.isBlank())
            throw AuthException.badRequest("Role is required");
        final UserRole role;
        try {
            role = UserRole.valueOf(requestedRole.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw AuthException.badRequest("Role must be DONOR or RECEIVER");
        }
        if (role == UserRole.ADMIN)
            throw AuthException.forbidden("Public registration cannot create an admin account");
        return role;
    }

    private static String normalizeEmail(String email) {
        if (email == null) throw AuthException.badRequest("Email is required");
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > 255 || !EMAIL_PATTERN.matcher(normalized).matches())
            throw AuthException.badRequest("A valid email address is required");
        return normalized;
    }

    private static void validatePassword(String password) {
        if (password == null || password.length() < 8)
            throw AuthException.badRequest("Password must contain at least 8 characters");
        if (password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw AuthException.badRequest("Password must not exceed 72 UTF-8 bytes");
    }

    private static String validatePhone(String phone) {
        String value = requiredText(phone, "Phone", 7, 20);
        if (!PHONE_PATTERN.matcher(value).matches()
                || value.chars().filter(Character::isDigit).count() < 7)
            throw AuthException.badRequest("Phone must contain at least 7 digits");
        return value;
    }

    private static String requiredText(String value, String field, int min, int max) {
        if (value == null) throw AuthException.badRequest(field + " is required");
        String trimmed = value.trim();
        if (trimmed.length() < min || trimmed.length() > max)
            throw AuthException.badRequest(field + " must contain " + min + " to " + max + " characters");
        return trimmed;
    }
}
