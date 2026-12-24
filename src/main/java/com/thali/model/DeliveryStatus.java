package com.thali.model;

/** ASSIGNED (offered to a partner) -> ACCEPTED (partner said yes) -> PICKED_UP (left the restaurant) -> DELIVERED. */
public enum DeliveryStatus {
    ASSIGNED, ACCEPTED, PICKED_UP, DELIVERED, CANCELLED
}
