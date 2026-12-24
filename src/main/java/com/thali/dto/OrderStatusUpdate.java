package com.thali.dto;

import com.thali.model.OrderStatus;
import java.time.Instant;

/**
 * The small message pushed over the WebSocket when an order changes status. It deliberately carries no personal data:
 * the page reacts by re-fetching the full order through the normal, authenticated REST API.
 */
public record OrderStatusUpdate(Long orderId, OrderStatus status, OrderStatus previousStatus, Instant at) {
}
