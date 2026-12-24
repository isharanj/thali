package com.thali.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** Used to create and to update a menu item. {@code available} is optional and defaults to true. */
public record MenuItemRequest(
    @NotNull Long categoryId,
    @NotBlank @Size(max = 120) String name,
    @Size(max = 500) String description,
    @NotNull @DecimalMin(value = "0.00") @Digits(integer = 8, fraction = 2) BigDecimal price,
    boolean vegetarian,
    Boolean available,
    @Size(max = 255) String imageUrl) {
}
