package com.thali.dto;

import java.math.BigDecimal;

/** A fixed place on the tracking map. */
public record MapPoint(BigDecimal latitude, BigDecimal longitude) {
}
