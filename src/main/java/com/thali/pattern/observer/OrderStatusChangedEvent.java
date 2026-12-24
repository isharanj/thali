package com.thali.pattern.observer;

import com.thali.model.OrderStatus;
import com.thali.model.Role;

/**
 * Design pattern: Observer (the message). Published whenever an order is placed or changes status.
 * It carries plain values, not entities, because observers run after the database transaction has ended.
 *
 * @param from      null when the order has just been placed
 * @param actorRole who caused the change
 */
public record OrderStatusChangedEvent(
    Long orderId,
    OrderStatus from,
    OrderStatus to,
    Role actorRole,
    String restaurantName,
    String customerEmail,
    String restaurantOwnerEmail) {
}
