package com.thali.dto;

import java.math.BigDecimal;
import java.util.List;

/** {@code restaurantId}/{@code restaurantName} are null while the cart is empty. {@code itemCount} is the sum of quantities. */
public record CartResponse(Long restaurantId, String restaurantName, List<CartItemResponse> items, int itemCount, BigDecimal subtotal) {
}
