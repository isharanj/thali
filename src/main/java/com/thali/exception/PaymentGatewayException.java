package com.thali.exception;

/** The payment provider could not be reached or refused the request. Mapped to HTTP 502 with code PAYMENT_GATEWAY_ERROR. */
public class PaymentGatewayException extends RuntimeException {

    public static final String CODE = "PAYMENT_GATEWAY_ERROR";

    public PaymentGatewayException(String message, Throwable cause) {
        super(message, cause);
    }
}
