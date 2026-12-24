package com.thali.dto;

import java.math.BigDecimal;

/** A dish ranked by portions sold (delivered orders only). */
public record TopDish(String name, long quantity, BigDecimal revenue) {
}
