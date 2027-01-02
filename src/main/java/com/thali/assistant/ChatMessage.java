package com.thali.assistant;

import java.util.List;

/** One entry of the conversation sent to the model, oldest first. */
public sealed interface ChatMessage {

    record FromCustomer(String text) implements ChatMessage {
    }

    /** An earlier answer, as plain text. */
    record FromAssistant(String text) implements ChatMessage {
    }

    /** The model asked for tools; always followed by their {@link ToolResults}. */
    record ToolRequest(ModelReply reply) implements ChatMessage {
    }

    record ToolResults(List<ToolResult> results) implements ChatMessage {
    }
}
