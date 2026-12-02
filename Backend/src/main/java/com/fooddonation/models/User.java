package com.fooddonation.models;

import com.fooddonation.models.enums.UserRole;

/** Represents one donor, receiver, or administrator account. */
public class User {
    private long userId;
    private String name;
    private String email;
    private String passwordHash;
    private String phone;
    private String address;
    private UserRole role;
    private boolean blocked;

    public User() {
    }

    public User(long userId, String name, String email, String passwordHash,
                String phone, String address, UserRole role, boolean blocked) {
        this.userId = userId;
        this.name = name;
        this.email = email;
        this.passwordHash = passwordHash;
        this.phone = phone;
        this.address = address;
        this.role = role;
        this.blocked = blocked;
    }

    /** Constructor for a new user whose database ID has not been generated yet. */
    public User(String name, String email, String passwordHash, String phone,
                String address, UserRole role) {
        this(0L, name, email, passwordHash, phone, address, role, false);
    }

    public long getUserId() { return userId; }
    public void setUserId(long userId) { this.userId = userId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public UserRole getRole() { return role; }
    public void setRole(UserRole role) { this.role = role; }
    public boolean isBlocked() { return blocked; }
    public void setBlocked(boolean blocked) { this.blocked = blocked; }
}
