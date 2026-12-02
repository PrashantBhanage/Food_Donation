package com.fooddonation.services.auth;
/** Login or registration response containing a bearer token and safe user data. */
public record AuthResponse(String accessToken, String tokenType,
                           long expiresIn, UserProfile user) {}
