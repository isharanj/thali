package com.thali.exception;

/** The AI provider could not be reached or refused the request. Mapped to HTTP 502 with code ASSISTANT_UNAVAILABLE. */
public class AssistantUnavailableException extends RuntimeException {

    public static final String CODE = "ASSISTANT_UNAVAILABLE";

    public AssistantUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
