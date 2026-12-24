package com.thali.dto;

import com.thali.model.ApprovalStatus;
import java.math.BigDecimal;

/** {@code rating} is the average of all reviews with one decimal, null while {@code ratingCount} is 0. */
public record RestaurantResponse(
    Long id,
    String name,
    String description,
    String cuisine,
    String addressLine,
    String city,
    String phone,
    BigDecimal latitude,
    BigDecimal longitude,
    BigDecimal deliveryFee,
    BigDecimal minOrderAmount,
    boolean open,
    boolean active,
    ApprovalStatus approvalStatus,
    String imageUrl,
    BigDecimal rating,
    int ratingCount) {
}
