package com.thali.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Everything on the reports page for one period. {@code restaurantId} is null when the report covers all
 * restaurants the caller may see. Revenue counts delivered orders only; orders are dated by when they were placed.
 */
public record SalesReport(
    LocalDate from,
    LocalDate to,
    Long restaurantId,
    BigDecimal totalRevenue,
    long deliveredOrders,
    List<DailyRevenue> revenuePerDay,
    List<TopDish> topDishes,
    List<HourlyOrders> busiestHours,
    DeliveryTimeStats deliveryTime) {
}
