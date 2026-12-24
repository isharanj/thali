package com.thali.dto;

import com.thali.model.DiscountType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Admin creates a coupon. Which of the optional fields are required depends on the type, checked by the service:
 * PERCENTAGE needs {@code discountValue} 1-100 (and may set {@code maxDiscount}); FLAT needs {@code discountValue} above 0;
 * FREE_DELIVERY takes no value and no max discount. Limits left out mean "unlimited".
 * {@code publicOffer} advertises the coupon to everyone; left out means no, so a private code is never published by accident.
 */
public record CouponRequest(
    @NotBlank @Pattern(regexp = "^[A-Za-z0-9_-]{3,40}$", message = "must be 3-40 letters, digits, dashes or underscores") String code,
    @Size(max = 200) String description,
    @NotNull DiscountType type,
    @Positive @Digits(integer = 8, fraction = 2) BigDecimal discountValue,
    @PositiveOrZero @Digits(integer = 8, fraction = 2) BigDecimal minOrderAmount,
    @Positive @Digits(integer = 8, fraction = 2) BigDecimal maxDiscount,
    @NotNull LocalDateTime validFrom,
    @NotNull LocalDateTime validUntil,
    @Positive Integer usageLimit,
    @Positive Integer perUserLimit,
    Boolean publicOffer) {
}
