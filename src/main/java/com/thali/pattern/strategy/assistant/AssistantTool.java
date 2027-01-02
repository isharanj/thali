package com.thali.pattern.strategy.assistant;

import java.util.List;
import java.util.Map;

/**
 * Design pattern: Strategy. One thing the chat assistant can look up. The model chooses a tool by its name and description while the
 * app is running, and the service runs whichever it chose through this interface, so a new ability is one new class.
 *
 * <p>Results are sent to an outside AI provider. Return only what an answer needs: no names, addresses, phone numbers or positions.
 */
public interface AssistantTool {

    String name();

    /** Tells the model what the tool does and when to use it. */
    String description();

    /** The arguments as JSON Schema properties, by argument name. Empty if there are none. */
    default Map<String, Object> parameters() {
        return Map.of();
    }

    default List<String> requiredParameters() {
        return List.of();
    }

    /**
     * @param customerEmail the logged-in customer, from the login token and never from the model
     * @param arguments     chosen by the model, so checked like any other outside input
     */
    Object run(String customerEmail, ToolArguments arguments);

    /** One entry of {@link #parameters()}. */
    static Map<String, Object> parameter(String type, String description) {
        return Map.of("type", type, "description", description);
    }
}
