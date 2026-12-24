package com.thali.pattern.strategy.assignment;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Design pattern: Strategy (LEAST_BUSY). Chooses the partner with the fewest unfinished deliveries, which spreads
 * orders evenly. Ties go to the nearer partner when positions are known, then to the lower user id.
 */
@Component
public class LeastBusyPartnerStrategy implements PartnerAssignmentStrategy {

    @Override
    public AssignmentStrategyType type() {
        return AssignmentStrategyType.LEAST_BUSY;
    }

    @Override
    public Optional<PartnerCandidate> choose(GeoPoint restaurantLocation, List<PartnerCandidate> candidates) {
        return candidates.stream().min(
            Comparator.comparingLong(PartnerCandidate::activeDeliveries)
                .thenComparingDouble((PartnerCandidate candidate) -> NearestPartnerStrategy.distanceKm(restaurantLocation, candidate))
                .thenComparing(candidate -> candidate.partner().getId()));
    }
}
