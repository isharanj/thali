package com.thali.dto;

import com.thali.model.OrderStatus;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Full order with its lines, itemized bill and status timeline. {@code deliveryAddress} is the text copied at order time.
 * {@code delivery} is null until a delivery partner has been offered the order.
 * {@code payment} says how and whether it is paid, and (until paid) what the browser needs to open Razorpay Checkout.
 * {@code review} is null until the customer has rated the order.
 */
public record OrderResponse(
    Long id,
    OrderStatus status,
    Long restaurantId,
    String restaurantName,
    String customerName,
    String deliveryAddress,
    List<OrderItemResponse> items,
    PriceBreakdown breakdown,
    String notes,
    LocalDateTime placedAt,
    DeliverySummary delivery,
    PaymentInfo payment,
    List<OrderStatusHistoryResponse> history,
    ReviewResponse review) {
}
