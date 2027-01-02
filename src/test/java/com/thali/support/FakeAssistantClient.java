package com.thali.support;

import com.thali.assistant.AssistantClient;
import com.thali.assistant.ChatMessage;
import com.thali.assistant.ModelReply;
import com.thali.assistant.ToolCall;
import com.thali.pattern.strategy.assistant.AssistantTool;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Stands in for Gemini in every integration test: it plays the replies a test has lined up and records what it was sent.
 * Like FakePaymentGateway it exists only in the test sources, and @Primary makes it win over the real GeminiClient.
 */
@Component
@Primary
public class FakeAssistantClient implements AssistantClient {

    private final Deque<Object> script = new ArrayDeque<>();
    private final List<List<ChatMessage>> received = new ArrayList<>();

    public void willAnswer(String text) {
        script.add(new ModelReply(text, List.of(), "raw"));
    }

    public void willCallTool(String name, Map<String, Object> arguments) {
        script.add(new ModelReply("", List.of(new ToolCall("call-1", name, arguments)), "raw"));
    }

    public void willFail(RuntimeException failure) {
        script.add(failure);
    }

    /** The conversation of each call, in order. */
    public List<List<ChatMessage>> received() {
        return received;
    }

    public void reset() {
        script.clear();
        received.clear();
    }

    @Override
    public boolean isConfigured() {
        return true;
    }

    @Override
    public ModelReply next(String instructions, List<AssistantTool> tools, List<ChatMessage> conversation) {
        received.add(conversation);
        Object next = script.remove();
        if (next instanceof RuntimeException failure) {
            throw failure;
        }
        return (ModelReply) next;
    }
}
