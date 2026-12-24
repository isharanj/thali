package com.thali.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** Used to create and to update a restaurant. {@code latitude}/{@code longitude} are optional but needed for NEAREST delivery assignment. {@code open} is optional (defaults to true on create, unchanged on update). */
public record RestaurantRequest(
    @NotBlank @Size(max = 120) String name,
    @Size(max = 500) String description,
    @Size(max = 60) String cuisine,
    @NotBlank @Size(max = 200) String addressLine,
    @NotBlank @Size(max = 80) String city,
    @Pattern(regexp = "^[0-9+ -]{7,20}$", message = "must be 7-20 digits, spaces, + or -") String phone,
    @NotNull @PositiveOrZero @Digits(integer = 8, fraction = 2) BigDecimal deliveryFee,
    @NotNull @PositiveOrZero @Digits(integer = 8, fraction = 2) BigDecimal minOrderAmount,
    @DecimalMin("-90") @DecimalMax("90") @Digits(integer = 2, fraction = 6) BigDecimal latitude,
    @DecimalMin("-180") @DecimalMax("180") @Digits(integer = 3, fraction = 6) BigDecimal longitude,
    Boolean open,
    @Size(max = 255) @Pattern(regexp = "^(https?://|/images/).+", message = "must start with http://, https:// or /images/") String imageUrl) {
}
