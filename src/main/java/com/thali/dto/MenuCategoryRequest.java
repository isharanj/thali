package com.thali.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** {@code sortOrder} is optional and defaults to 0. */
public record MenuCategoryRequest(@NotBlank @Size(max = 80) String name, @PositiveOrZero Integer sortOrder) {
}
