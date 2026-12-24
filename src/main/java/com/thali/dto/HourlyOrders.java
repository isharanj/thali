package com.thali.dto;

/** How many orders were placed in one hour of the day (0-23, server time). */
public record HourlyOrders(int hour, long orders) {
}
