package com.thali.exception;

/** The order is in a state that does not allow the requested action (e.g. cancelling while PREPARING). Mapped to HTTP 409 with {@link #CODE}. */
public class InvalidOrderTransitionException extends BusinessRuleException {

    public static final String CODE = "INVALID_ORDER_TRANSITION";

    public InvalidOrderTransitionException(String message) {
        super(message);
    }

    public String getCode() {
        return CODE;
    }
}
