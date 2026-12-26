package com.thali.dto;

/**
 * What the customer's live map shows. Any part can be null: a restaurant or address saved without a map position,
 * and a rider who is not on the way or has not sent a position yet.
 */
public record TrackingResponse(MapPoint restaurant, MapPoint destination, RiderPosition rider) {
}
