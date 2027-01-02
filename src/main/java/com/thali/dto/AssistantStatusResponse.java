package com.thali.dto;

/** Whether the assistant is switched on here, so the browser shows the chat button only where it works. */
public record AssistantStatusResponse(boolean available) {
}
