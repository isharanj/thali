package com.thali.dto;

import java.math.BigDecimal;

/** A dish found by searching across restaurants, so it says where it is sold. {@code rating} is the restaurant's, null without reviews. */
public record DishResponse(
    Long id,
    String name,
    String description,
    BigDecimal price,
    boolean vegetarian,
    Long restaurantId,
    String restaurantName,
    String cuisine,
    String city,
    boolean restaurantOpen,
    BigDecimal rating) {
}
