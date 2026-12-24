package com.thali.exception;

/** A payment or webhook signature is wrong or does not belong to this order. Mapped to HTTP 400 with the given code. */
public class PaymentVerificationException extends RuntimeException {

    public static final String INVALID_PAYMENT_SIGNATURE = "INVALID_PAYMENT_SIGNATURE";
    public static final String PAYMENT_ORDER_MISMATCH = "PAYMENT_ORDER_MISMATCH";
    public static final String INVALID_WEBHOOK_SIGNATURE = "INVALID_WEBHOOK_SIGNATURE";

    private final String code;

    public PaymentVerificationException(String message, String code) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
