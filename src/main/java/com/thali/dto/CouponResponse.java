package com.thali.dto;

import com.thali.model.DiscountType;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CouponResponse(
    Long id,
    String code,
    String description,
    DiscountType type,
    BigDecimal discountValue,
    BigDecimal minOrderAmount,
    BigDecimal maxDiscount,
    LocalDateTime validFrom,
    LocalDateTime validUntil,
    Integer usageLimit,
    Integer perUserLimit,
    boolean active,
    boolean publicOffer) {
}
