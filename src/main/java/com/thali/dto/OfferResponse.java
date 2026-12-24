package com.thali.dto;

import com.thali.model.DiscountType;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** A coupon as customers see it. How often it may be used and has been used stays internal (see {@link CouponResponse} for admins). */
public record OfferResponse(
    String code,
    String description,
    DiscountType type,
    BigDecimal discountValue,
    BigDecimal maxDiscount,
    BigDecimal minOrderAmount,
    LocalDateTime validUntil) {
}
