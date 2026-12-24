package com.thali.dto;

/** Returned by register and login. The client sends {@code token} back as {@code Authorization: Bearer <token>}. */
public record AuthResponse(String token, String tokenType, long expiresInSeconds, UserResponse user) {
}
