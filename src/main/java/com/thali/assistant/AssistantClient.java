package com.thali.assistant;

import com.thali.pattern.strategy.assistant.AssistantTool;
import java.util.List;

/**
 * The call we make TO an AI provider. The rest of the application only knows this interface, so tests can use a fake
 * and another provider is one new class.
 */
public interface AssistantClient {

    /** False if no API key is set; then {@link #next} always fails. */
    boolean isConfigured();

    /**
     * Sends the conversation and returns the model's next step. Keeps no state: every call carries the whole conversation.
     *
     * @param instructions our own rules for the model, kept apart from anything a customer typed
     * @throws com.thali.exception.AssistantNotConfiguredException if no API key is set
     * @throws com.thali.exception.AssistantBusyException          if the provider's quota is used up
     * @throws com.thali.exception.AssistantUnavailableException   if the provider cannot be reached or refuses
     */
    ModelReply next(String instructions, List<AssistantTool> tools, List<ChatMessage> conversation);
}
