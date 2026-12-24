package com.thali.exception;

/** The coupon cannot be used (unknown, expired, order too small, used up, ...). The message says why. Mapped to HTTP 409 with {@link #CODE}. */
public class InvalidCouponException extends BusinessRuleException {

    public static final String CODE = "INVALID_COUPON";

    public InvalidCouponException(String message) {
        super(message);
    }

    public String getCode() {
        return CODE;
    }
}
