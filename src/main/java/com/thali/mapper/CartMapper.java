package com.thali.mapper;

import com.thali.dto.CartItemResponse;
import com.thali.dto.CartResponse;
import com.thali.model.Cart;
import com.thali.model.CartItem;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;

public final class CartMapper {

    private CartMapper() {
    }

    public static CartResponse empty() {
        return new CartResponse(null, null, List.of(), 0, BigDecimal.ZERO);
    }

    public static CartResponse toResponse(Cart cart) {
        List<CartItemResponse> items = cart.getItems().stream()
            .map(CartMapper::toResponse)
            .sorted(Comparator.comparing(CartItemResponse::name).thenComparing(CartItemResponse::menuItemId))
            .toList();
        if (items.isEmpty()) {
            return empty();
        }
        int itemCount = items.stream().mapToInt(CartItemResponse::quantity).sum();
        BigDecimal subtotal = items.stream().map(CartItemResponse::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CartResponse(cart.getRestaurant().getId(), cart.getRestaurant().getName(), items, itemCount, subtotal);
    }

    private static CartItemResponse toResponse(CartItem line) {
        BigDecimal unitPrice = line.getMenuItem().getPrice();
        return new CartItemResponse(
            line.getMenuItem().getId(),
            line.getMenuItem().getName(),
            unitPrice,
            line.getQuantity(),
            unitPrice.multiply(BigDecimal.valueOf(line.getQuantity())),
            line.getMenuItem().isAvailable(),
            line.getMenuItem().isVegetarian(),
            line.getMenuItem().getImageUrl());
    }
}
