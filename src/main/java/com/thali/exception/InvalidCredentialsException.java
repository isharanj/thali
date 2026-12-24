package com.thali.exception;

/** Thrown when login fails. The message is deliberately the same for "no such user" and "wrong password". Mapped to HTTP 401. */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("Invalid email or password");
    }
}
