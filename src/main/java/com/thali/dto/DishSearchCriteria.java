package com.thali.dto;

import java.math.BigDecimal;

/**
 * Optional filters, all combined with AND; {@code null} means "don't filter on this". {@code text} is looked for in the dish's name and
 * description, {@code cuisine} and {@code city} must match exactly (case-insensitive), {@code vegetarianOnly} hides non-vegetarian dishes.
 */
public record DishSearchCriteria(String text, String cuisine, String city, boolean vegetarianOnly, BigDecimal maxPrice) {
}
