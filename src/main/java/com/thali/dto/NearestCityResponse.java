package com.thali.dto;

/** The city of the restaurant closest to a position. {@code nearby} is false when even that one is too far away to deliver. */
public record NearestCityResponse(String city, long distanceKm, boolean nearby) {
}
