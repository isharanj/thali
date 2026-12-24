package com.thali.pattern.observer;

/**
 * Design pattern: Observer (the message). Published when a delivery is offered to a partner.
 * Plain values only, because observers run after the transaction has ended.
 */
public record DeliveryAssignedEvent(Long orderId, String partnerEmail, String restaurantName) {
}
