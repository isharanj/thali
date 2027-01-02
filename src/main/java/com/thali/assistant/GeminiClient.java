package com.thali.assistant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.thali.exception.AssistantBusyException;
import com.thali.exception.AssistantNotConfiguredException;
import com.thali.exception.AssistantUnavailableException;
import com.thali.pattern.strategy.assistant.AssistantTool;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Talks to Gemini's generateContent REST API. The key travels in a header, not in the URL, so it cannot end up in a log line.
 * The provider's raw error text stays in the server log and is never shown to a customer.
 */
@Component
public class GeminiClient implements AssistantClient {

    private static final int MAX_OUTPUT_TOKENS = 1024;
    private static final TypeReference<Map<String, Object>> JSON_OBJECT = new TypeReference<>() { };

    private final RestClient client;
    private final AssistantProperties properties;
    private final ObjectMapper objectMapper;

    public GeminiClient(RestClient geminiRestClient, AssistantProperties properties, ObjectMapper objectMapper) {
        this.client = geminiRestClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean isConfigured() {
        return properties.isConfigured();
    }

    @Override
    public ModelReply next(String instructions, List<AssistantTool> tools, List<ChatMessage> conversation) {
        if (!isConfigured()) {
            throw new AssistantNotConfiguredException();
        }
        Map<String, Object> body = Map.of(
            "systemInstruction", Map.of("parts", List.of(text(instructions))),
            "contents", conversation.stream().map(this::toContent).toList(),
            "tools", List.of(Map.of("functionDeclarations", tools.stream().map(GeminiClient::toDeclaration).toList())),
            "generationConfig", Map.of("maxOutputTokens", MAX_OUTPUT_TOKENS));
        try {
            JsonNode response = client.post()
                .uri("/models/{model}:generateContent", properties.model())
                .header("x-goog-api-key", properties.apiKey())
                .body(body)
                .retrieve()
                .body(JsonNode.class);
            if (response == null) {
                throw new AssistantUnavailableException("Gemini sent an empty response", null);
            }
            return toReply(response.path("candidates").path(0).path("content"));
        } catch (HttpClientErrorException.TooManyRequests ex) {
            throw new AssistantBusyException("The assistant is busy right now. Please try again later.", ex);
        } catch (RestClientException ex) {
            throw new AssistantUnavailableException("Gemini could not process the request", ex);
        }
    }

    // ---- our types -> Gemini's JSON ----

    private Object toContent(ChatMessage message) {
        return switch (message) {
            case ChatMessage.FromCustomer customer -> content("user", List.of(text(customer.text())));
            case ChatMessage.FromAssistant assistant -> content("model", List.of(text(assistant.text())));
            case ChatMessage.ToolRequest request -> request.reply().raw();
            case ChatMessage.ToolResults results -> content("user", results.results().stream().map(GeminiClient::toFunctionResponse).toList());
        };
    }

    private static Map<String, Object> content(String role, List<Map<String, Object>> parts) {
        return Map.of("role", role, "parts", parts);
    }

    private static Map<String, Object> text(String text) {
        return Map.of("text", text);
    }

    private static Map<String, Object> toFunctionResponse(ToolResult result) {
        Map<String, Object> response = new LinkedHashMap<>();
        if (result.call().id() != null) {
            response.put("id", result.call().id());
        }
        response.put("name", result.call().name());
        response.put("response", Map.of(result.failed() ? "error" : "result", result.content()));
        return Map.of("functionResponse", response);
    }

    private static Map<String, Object> toDeclaration(AssistantTool tool) {
        Map<String, Object> declaration = new LinkedHashMap<>();
        declaration.put("name", tool.name());
        declaration.put("description", tool.description());
        if (!tool.parameters().isEmpty()) { // Gemini does not accept an object schema without properties
            declaration.put("parameters", Map.of("type", "object", "properties", tool.parameters(), "required", tool.requiredParameters()));
        }
        return declaration;
    }

    // ---- Gemini's JSON -> our types ----

    /** A missing content (for example a blocked answer) becomes an empty reply; the service has a sentence for that. */
    private ModelReply toReply(JsonNode content) {
        StringBuilder text = new StringBuilder();
        List<ToolCall> calls = new ArrayList<>();
        for (JsonNode part : content.path("parts")) {
            JsonNode call = part.path("functionCall");
            if (call.isObject()) {
                Map<String, Object> arguments = call.path("args").isObject() ? objectMapper.convertValue(call.path("args"), JSON_OBJECT) : Map.of();
                calls.add(new ToolCall(call.path("id").asText(null), call.path("name").asText(""), arguments));
            } else if (!part.path("thought").asBoolean()) { // thoughts are the model's notes to itself
                text.append(part.path("text").asText(""));
            }
        }
        return new ModelReply(text.toString().trim(), List.copyOf(calls), content);
    }
}
