package com.thali.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Sets the quantity to exactly this value. To remove a line, use DELETE. */
public record UpdateCartItemRequest(@NotNull @Min(1) @Max(50) Integer quantity) {
}
