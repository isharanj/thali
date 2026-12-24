package com.thali.exception;

/** Online payments were asked for but no Razorpay keys are set. Mapped to HTTP 503 with code PAYMENTS_NOT_CONFIGURED. */
public class PaymentsNotConfiguredException extends RuntimeException {

    public static final String CODE = "PAYMENTS_NOT_CONFIGURED";

    public PaymentsNotConfiguredException() {
        super("Online payments are not available right now. Choose cash on delivery or try again later.");
    }
}
