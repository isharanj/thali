package com.thali.exception;

/** The action exists in the order's current state, but the caller's role may not perform it. Mapped to HTTP 403. */
public class ActionNotPermittedException extends RuntimeException {

    public ActionNotPermittedException(String message) {
        super(message);
    }
}
