package com.thali.exception;

/**
 * Thrown when a customer adds an item from restaurant B while the cart holds items from restaurant A.
 * Mapped to HTTP 409 with {@link #CODE}, so the frontend can ask "clear your cart?" and retry with replaceCart=true.
 */
public class CartRestaurantConflictException extends BusinessRuleException {

    public static final String CODE = "CART_RESTAURANT_CONFLICT";

    public CartRestaurantConflictException(String currentRestaurant, String requestedRestaurant) {
        super("Your cart already has items from '" + currentRestaurant + "'. "
            + "Clear it to order from '" + requestedRestaurant + "' instead.");
    }

    public String getCode() {
        return CODE;
    }
}
