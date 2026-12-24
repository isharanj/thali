package com.thali.pattern.strategy.assignment;

import com.thali.model.User;

/**
 * A delivery partner who could take an order.
 *
 * @param location         last known position; null if they never shared it
 * @param activeDeliveries deliveries they already have that are not finished (assigned, accepted or picked up)
 */
public record PartnerCandidate(User partner, GeoPoint location, long activeDeliveries) {
}
