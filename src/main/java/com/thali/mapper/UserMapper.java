package com.thali.mapper;

import com.thali.dto.UserResponse;
import com.thali.model.User;

/** Converts the User entity to its API shape, so entities never leave the service layer. */
public final class UserMapper {

    private UserMapper() {
    }

    public static UserResponse toResponse(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getFullName(), user.getPhone(), user.getRole());
    }
}
