package com.fooddonation.services.admin;

/** Safe admin-facing user projection. Deliberately excludes password hashes and credentials. */
public record AdminUserView(
        long userId,
        String name,
        String email,
        String phone,
        String address,
        String role,
        boolean blocked
) { }
