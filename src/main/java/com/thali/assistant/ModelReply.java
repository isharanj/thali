package com.thali.assistant;

import java.util.List;

/**
 * One answer of the model: either a text for the customer or tools it wants to use first.
 *
 * @param text      empty if the model only asks for tools, or gave no answer at all
 * @param toolCalls empty when this is the final answer
 * @param raw       the provider's own form of this answer. It must go back unchanged with the tool results, because it can carry
 *                  data only the provider understands (Gemini's "thought signatures").
 */
public record ModelReply(String text, List<ToolCall> toolCalls, Object raw) {

    public boolean wantsTools() {
        return !toolCalls.isEmpty();
    }
}
