package com.thali.dto;

import com.thali.model.Role;

/** What the API shows about a user. Never includes the password hash. */
public record UserResponse(Long id, String email, String fullName, String phone, Role role) {
}
