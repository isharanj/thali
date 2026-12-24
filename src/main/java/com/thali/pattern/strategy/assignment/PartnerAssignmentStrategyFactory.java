package com.thali.pattern.strategy.assignment;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Design pattern: Factory. Hands out the assignment strategy chosen in configuration
 * ({@code thali.delivery.assignment-strategy}, default NEAREST). A misspelled value stops the application at startup.
 */
@Component
public class PartnerAssignmentStrategyFactory {

    private final Map<AssignmentStrategyType, PartnerAssignmentStrategy> strategies = new EnumMap<>(AssignmentStrategyType.class);
    private final AssignmentStrategyType configured;

    public PartnerAssignmentStrategyFactory(List<PartnerAssignmentStrategy> all,
                                            @Value("${thali.delivery.assignment-strategy:NEAREST}") AssignmentStrategyType configured) {
        for (PartnerAssignmentStrategy strategy : all) {
            if (strategies.put(strategy.type(), strategy) != null) {
                throw new IllegalStateException("Two assignment strategies handle " + strategy.type());
            }
        }
        for (AssignmentStrategyType type : AssignmentStrategyType.values()) {
            if (!strategies.containsKey(type)) {
                throw new IllegalStateException("No assignment strategy class for " + type);
            }
        }
        this.configured = configured;
    }

    /** The strategy selected by configuration. */
    public PartnerAssignmentStrategy current() {
        return strategies.get(configured);
    }

    public PartnerAssignmentStrategy strategyFor(AssignmentStrategyType type) {
        return strategies.get(type);
    }
}
