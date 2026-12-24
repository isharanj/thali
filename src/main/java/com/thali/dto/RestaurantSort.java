package com.thali.dto;

/** The only fields the API lets clients sort by (a whitelist, so clients can't sort by arbitrary columns). */
public enum RestaurantSort {
    NAME("name"),
    DELIVERY_FEE("deliveryFee"),
    MIN_ORDER("minOrderAmount"),
    NEWEST("createdAt"),
    RATING("ratingAverage", "ratingCount"); // equal averages: the one with more reviews counts as higher

    private final String[] properties;

    RestaurantSort(String... properties) {
        this.properties = properties;
    }

    public String[] properties() {
        return properties.clone();
    }
}
