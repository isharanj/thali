package com.thali.exception;

/** The assistant was asked something but no Gemini key is set. Mapped to HTTP 503 with code ASSISTANT_NOT_CONFIGURED. */
public class AssistantNotConfiguredException extends RuntimeException {

    public static final String CODE = "ASSISTANT_NOT_CONFIGURED";

    public AssistantNotConfiguredException() {
        super("The assistant is not available right now. You can still search and order as usual.");
    }
}
