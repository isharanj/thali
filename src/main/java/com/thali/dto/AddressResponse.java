package com.thali.dto;

import java.math.BigDecimal;

public record AddressResponse(Long id, String label, String line1, String line2, String city, String postalCode,
                              BigDecimal latitude, BigDecimal longitude, boolean defaultAddress) {
}
