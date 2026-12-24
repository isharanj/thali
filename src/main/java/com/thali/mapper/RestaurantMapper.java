package com.thali.mapper;

import com.thali.dto.RestaurantResponse;
import com.thali.model.Restaurant;

public final class RestaurantMapper {

    private RestaurantMapper() {
    }

    public static RestaurantResponse toResponse(Restaurant restaurant) {
        return new RestaurantResponse(
            restaurant.getId(),
            restaurant.getName(),
            restaurant.getDescription(),
            restaurant.getCuisine(),
            restaurant.getAddressLine(),
            restaurant.getCity(),
            restaurant.getPhone(),
            restaurant.getLatitude(),
            restaurant.getLongitude(),
            restaurant.getDeliveryFee(),
            restaurant.getMinOrderAmount(),
            restaurant.isOpen(),
            restaurant.isActive(),
            restaurant.getApprovalStatus(),
            restaurant.getImageUrl(),
            restaurant.getRatingAverage(),
            restaurant.getRatingCount());
    }
}
