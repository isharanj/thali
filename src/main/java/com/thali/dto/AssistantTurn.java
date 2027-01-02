package com.thali.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** An earlier line of the chat. */
public record AssistantTurn(@NotNull AssistantRole role, @NotBlank @Size(max = 5000) String text) {
}
