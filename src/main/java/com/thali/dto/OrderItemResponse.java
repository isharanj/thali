package com.thali.dto;

import java.math.BigDecimal;

/** Name and unit price as they were when the order was placed. */
public record OrderItemResponse(String name, BigDecimal unitPrice, int quantity, BigDecimal lineTotal) {
}
