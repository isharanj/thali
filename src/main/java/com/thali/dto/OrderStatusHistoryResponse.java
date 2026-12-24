package com.thali.dto;

import com.thali.model.OrderStatus;
import com.thali.model.Role;
import java.time.LocalDateTime;

/** {@code from} is null for the first entry (order placed). */
public record OrderStatusHistoryResponse(OrderStatus from, OrderStatus to, Role changedByRole, String note, LocalDateTime at) {
}
