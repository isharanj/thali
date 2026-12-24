package com.thali.dto;

import java.math.BigDecimal;

public record MenuItemResponse(
    Long id,
    Long categoryId,
    String name,
    String description,
    BigDecimal price,
    boolean vegetarian,
    boolean available,
    String imageUrl) {
}
