package com.thali.dto;

import java.math.BigDecimal;

/** {@code unitPrice} is today's menu price (a cart is not a price promise; the order step copies it). {@code available} is false if the dish was switched off since it was added. */
public record CartItemResponse(Long menuItemId, String name, BigDecimal unitPrice, int quantity, BigDecimal lineTotal, boolean available,
                               boolean vegetarian, String imageUrl) {
}
