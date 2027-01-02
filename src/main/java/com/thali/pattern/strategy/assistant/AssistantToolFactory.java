package com.thali.pattern.strategy.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Design pattern: Factory. Finds the tool for the name the model asked for. Spring passes in every tool bean, so a new tool class is
 * found automatically; startup fails if two share a name.
 */
@Component
public class AssistantToolFactory {

    private final Map<String, AssistantTool> tools = new LinkedHashMap<>();

    public AssistantToolFactory(List<AssistantTool> all) {
        for (AssistantTool tool : all) {
            if (tools.put(tool.name(), tool) != null) {
                throw new IllegalStateException("Two assistant tools are named " + tool.name());
            }
        }
    }

    public List<AssistantTool> all() {
        return List.copyOf(tools.values());
    }

    /** Empty if there is no such tool: models sometimes make a name up. */
    public Optional<AssistantTool> find(String name) {
        return Optional.ofNullable(tools.get(name));
    }
}
