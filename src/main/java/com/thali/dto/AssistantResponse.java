package com.thali.dto;

/** The assistant's answer as plain text. It is written by an AI model: always show it as text, never as HTML. */
public record AssistantResponse(String reply) {
}
