package com.thali.dto;

import java.math.BigDecimal;

/**
 * Optional filters, all combined with AND. {@code null} means "don't filter on this".
 * <ul>
 *   <li>{@code query}: the search box. The restaurant's name or cuisine, or the name of an available dish, contains this text</li>
 *   <li>{@code name}: restaurant name contains this text</li>
 *   <li>{@code cuisine}, {@code city}: exact match (case-insensitive)</li>
 *   <li>{@code vegOnly}: true = pure-veg restaurants (every available dish is vegetarian)</li>
 *   <li>{@code minPrice}/{@code maxPrice}: restaurant has at least one available dish priced in this range</li>
 *   <li>{@code minRating}: average rating of at least this; restaurants without reviews are left out</li>
 * </ul>
 */
public record RestaurantSearchCriteria(String name, String cuisine, String city, Boolean vegOnly,
                                       BigDecimal minPrice, BigDecimal maxPrice, String query,
                                       BigDecimal minRating) {
}
