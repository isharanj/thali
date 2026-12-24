package com.thali.exception;

/** Thrown by services when the request itself is not acceptable (e.g. registering as ADMIN). Mapped to HTTP 400. */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
