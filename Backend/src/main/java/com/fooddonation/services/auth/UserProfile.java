package com.fooddonation.services.auth;
import com.fooddonation.models.User;
/** Safe public account representation; it excludes the password hash. */
public record UserProfile(long userId, String name, String email,
                          String phone, String address, String role) {
    public static UserProfile from(User user) {
        return new UserProfile(user.getUserId(), user.getName(), user.getEmail(),
                user.getPhone(), user.getAddress(), user.getRole().name());
    }
}
