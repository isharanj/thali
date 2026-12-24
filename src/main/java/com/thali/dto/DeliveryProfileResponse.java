package com.thali.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record DeliveryProfileResponse(BigDecimal latitude, BigDecimal longitude, boolean available, LocalDateTime locationUpdatedAt) {
}
