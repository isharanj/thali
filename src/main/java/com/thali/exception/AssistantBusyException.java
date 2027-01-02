package com.thali.exception;

/** Too many messages: our own limit or the AI provider's quota. Mapped to HTTP 429 with code ASSISTANT_BUSY. The message is shown to the customer. */
public class AssistantBusyException extends RuntimeException {

    public static final String CODE = "ASSISTANT_BUSY";

    public AssistantBusyException(String message) {
        this(message, null);
    }

    public AssistantBusyException(String message, Throwable cause) {
        super(message, cause);
    }
}
