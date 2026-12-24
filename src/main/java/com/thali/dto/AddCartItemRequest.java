package com.thali.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * {@code replaceCart = true} means "I confirm: empty my cart first". The client sends it after the customer
 * answers yes to the CART_RESTAURANT_CONFLICT question.
 */
public record AddCartItemRequest(
    @NotNull Long menuItemId,
    @NotNull @Min(1) @Max(50) Integer quantity,
    boolean replaceCart) {
}
