package com.thali.dto;

import com.thali.model.DeliveryStatus;
import java.time.LocalDateTime;

public record DeliveryAssignmentResponse(
    Long id,
    Long orderId,
    String restaurantName,
    String deliveryAddress,
    DeliveryStatus status,
    LocalDateTime assignedAt,
    LocalDateTime pickedUpAt,
    LocalDateTime deliveredAt) {
}
