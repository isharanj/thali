package com.thali.dto;

import com.thali.model.PaymentMethod;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Deliberately has no prices or totals: the server calculates everything from the cart, the current menu and the coupon. */
public record CheckoutRequest(
    @NotNull Long addressId,
    @NotNull PaymentMethod paymentMethod,
    @Size(max = 255) String notes,
    @Size(max = 40) String couponCode) {
}
