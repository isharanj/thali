package com.thali.dto;

import java.util.List;

/** What checkout would charge right now for the cart: the lines plus the itemized bill. Nothing is saved. */
public record QuoteResponse(Long restaurantId, String restaurantName, List<CartItemResponse> items, PriceBreakdown breakdown) {
}
