package com.thali.dto;

import com.thali.model.OrderStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** One row of an order list. */
public record OrderSummaryResponse(Long id, OrderStatus status, String restaurantName, String customerName,
                                   BigDecimal totalAmount, LocalDateTime placedAt, String restaurantImageUrl) {
}
