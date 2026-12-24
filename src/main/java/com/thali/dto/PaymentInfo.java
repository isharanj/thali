package com.thali.dto;

import com.thali.model.PaymentMethod;
import com.thali.model.PaymentStatus;
import java.math.BigDecimal;

/**
 * Payment state of an order. {@code razorpayOrderId} and {@code razorpayKeyId} are what the browser needs to open
 * Razorpay Checkout, so they are only filled while the customer still has to pay (online, PENDING or FAILED).
 * The key secret never appears here.
 */
public record PaymentInfo(
    PaymentMethod method,
    PaymentStatus status,
    BigDecimal amount,
    String currency,
    String razorpayOrderId,
    String razorpayKeyId,
    String failureReason) {
}
