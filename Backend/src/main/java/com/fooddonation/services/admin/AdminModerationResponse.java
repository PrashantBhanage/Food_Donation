package com.fooddonation.services.admin;

/** Result returned after an admin blocks or unblocks an account. */
public record AdminModerationResponse(
        long userId,
        String role,
        boolean blocked,
        boolean changed,
        String message
) { }
