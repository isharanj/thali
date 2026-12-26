package com.thali.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Where the rider was at a moment. The same shape is used by the REST answer and by the live WebSocket message. */
public record RiderPosition(BigDecimal latitude, BigDecimal longitude, LocalDateTime at) {
}
