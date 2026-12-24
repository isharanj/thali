package com.thali.dto;

import com.thali.model.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** {@code role} is optional and defaults to CUSTOMER. ADMIN cannot be requested here. Passwords are capped at 72 because BCrypt ignores anything longer. */
public record RegisterRequest(
    @NotBlank @Email @Size(max = 255) String email,
    @NotBlank @Size(min = 8, max = 72) String password,
    @NotBlank @Size(max = 120) String fullName,
    @Pattern(regexp = "^[0-9+ -]{7,20}$", message = "must be 7-20 digits, spaces, + or -") String phone,
    Role role) {
}
