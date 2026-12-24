package com.thali.dto;

/**
 * Average minutes for delivered orders. {@code avgMinutesPlacedToDelivered} is the customer's wait; {@code avgMinutesPickedUpToDelivered}
 * is the ride only. Both are null when there are no deliveries in the period.
 */
public record DeliveryTimeStats(long deliveries, Double avgMinutesPlacedToDelivered, Double avgMinutesPickedUpToDelivered) {
}
