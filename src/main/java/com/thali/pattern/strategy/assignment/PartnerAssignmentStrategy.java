package com.thali.pattern.strategy.assignment;

import java.util.List;
import java.util.Optional;

/**
 * Design pattern: Strategy. Each class is one interchangeable rule for choosing which delivery partner gets an order.
 * Which one is used is a configuration setting ({@code thali.delivery.assignment-strategy}), so switching rules needs
 * no code change, and a new rule (say, "highest rated") is one new class.
 *
 * A strategy only chooses; finding the candidates and saving the assignment is done by {@code DeliveryAssignmentService}.
 */
public interface PartnerAssignmentStrategy {

    AssignmentStrategyType type();

    /**
     * @param restaurantLocation where the food is picked up; null if the restaurant has not set its position
     * @param candidates         eligible partners (on duty, active), in any order
     * @return the chosen partner, or empty if there are no candidates. Ties are broken the same way every time.
     */
    Optional<PartnerCandidate> choose(GeoPoint restaurantLocation, List<PartnerCandidate> candidates);
}
