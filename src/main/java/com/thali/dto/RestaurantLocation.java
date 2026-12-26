package com.thali.dto;

import java.math.BigDecimal;

/** Where a restaurant is, without the rest of the row: all that is needed to find the city closest to a customer. */
public record RestaurantLocation(String city, BigDecimal latitude, BigDecimal longitude) {
}
