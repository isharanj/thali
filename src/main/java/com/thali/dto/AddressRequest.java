package com.thali.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** The customer's first address becomes the default automatically; {@code makeDefault} moves the default later. */
public record AddressRequest(
    @NotBlank @Size(max = 40) String label,
    @NotBlank @Size(max = 150) String line1,
    @Size(max = 150) String line2,
    @NotBlank @Size(max = 80) String city,
    @NotBlank @Pattern(regexp = "^[A-Za-z0-9 -]{3,20}$", message = "must be 3-20 letters, digits, spaces or dashes") String postalCode,
    @DecimalMin("-90") @DecimalMax("90") @Digits(integer = 2, fraction = 6) BigDecimal latitude,
    @DecimalMin("-180") @DecimalMax("180") @Digits(integer = 3, fraction = 6) BigDecimal longitude,
    boolean makeDefault) {
}
