package com.thali.assistant;

import java.util.Map;

/**
 * The model asks us to run one of our tools. It only asks: our code decides what really happens.
 *
 * @param id the provider's id for this call, or null if it sent none
 */
public record ToolCall(String id, String name, Map<String, Object> arguments) {
}
