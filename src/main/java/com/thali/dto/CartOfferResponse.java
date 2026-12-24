package com.thali.dto;

import java.math.BigDecimal;

/**
 * An offer, checked against the customer's current cart. If it is {@code usable}, {@code saving} says how much less the whole
 * bill would be (GST included). If not, {@code saving} is null and {@code reason} says why.
 */
public record CartOfferResponse(OfferResponse offer, boolean usable, BigDecimal saving, String reason) {
}
