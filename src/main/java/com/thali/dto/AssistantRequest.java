package com.thali.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * A question for the assistant. The server stores no chats, so the browser sends the last lines along in {@code history}
 * (oldest first, optional); without them the assistant would not know what "the second one" means.
 */
public record AssistantRequest(@NotBlank @Size(max = 500) String message,
                               @Size(max = 10) List<@NotNull @Valid AssistantTurn> history) {
}
