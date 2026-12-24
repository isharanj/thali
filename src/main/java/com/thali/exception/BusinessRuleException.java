package com.thali.exception;

/** Thrown by services when a request is valid but breaks a business rule (e.g. illegal order state change). Mapped to HTTP 409. */
public class BusinessRuleException extends RuntimeException {

    public BusinessRuleException(String message) {
        super(message);
    }
}
