package com.thali.model;

/**
 * The persisted order status. Which status may follow which, and who may trigger it, is decided by the
 * state classes in {@code com.thali.pattern.state} (State pattern), not here.
 */
public enum OrderStatus {
    PLACED, ACCEPTED, PREPARING, OUT_FOR_DELIVERY, DELIVERED, CANCELLED
}
