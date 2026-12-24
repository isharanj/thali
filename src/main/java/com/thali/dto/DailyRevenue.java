package com.thali.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Money from delivered orders placed on one day. Days without orders are included with zero. */
public record DailyRevenue(LocalDate date, BigDecimal revenue, long orders) {
}
