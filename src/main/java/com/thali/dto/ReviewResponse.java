package com.thali.dto;

import java.time.LocalDateTime;

/** {@code customerName} is shortened ("Asha K."), because reviews are public. {@code comment} is null when only stars were given. */
public record ReviewResponse(Long id, int rating, String comment, String customerName, LocalDateTime createdAt) {
}
