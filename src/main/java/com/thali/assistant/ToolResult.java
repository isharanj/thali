package com.thali.assistant;

/** What a tool returned for a call, or a short error text the model can react to. Turned into JSON for the model. */
public record ToolResult(ToolCall call, Object content, boolean failed) {

    public static ToolResult success(ToolCall call, Object content) {
        return new ToolResult(call, content, false);
    }

    public static ToolResult failure(ToolCall call, String reason) {
        return new ToolResult(call, reason, true);
    }
}
