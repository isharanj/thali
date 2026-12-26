package com.thali.pattern.observer;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Design pattern: Observer (the message). Published when the rider of an order that is on its way reports a new position. */
public record RiderMovedEvent(Long orderId, BigDecimal latitude, BigDecimal longitude, LocalDateTime at) {
}
