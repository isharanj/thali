package com.thali.model;

/**
 * PERCENTAGE: a percent off the food (optionally capped by max_discount).
 * FLAT: a fixed amount off the food.
 * FREE_DELIVERY: the delivery fee is waived.
 */
public enum DiscountType {
    PERCENTAGE, FLAT, FREE_DELIVERY
}
