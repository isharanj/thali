package com.thali.pattern.strategy.assignment;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Design pattern: Strategy (NEAREST). Chooses the partner closest to the restaurant (Haversine distance).
 *
 * A partner whose position is unknown counts as infinitely far away, so they are chosen only when nobody has a
 * position. If the restaurant has no position either, nothing can be measured and the choice falls back to the
 * least busy partner. Ties on distance go to the less busy partner, then to the lower user id.
 */
@Component
public class NearestPartnerStrategy implements PartnerAssignmentStrategy {

    @Override
    public AssignmentStrategyType type() {
        return AssignmentStrategyType.NEAREST;
    }

    @Override
    public Optional<PartnerCandidate> choose(GeoPoint restaurantLocation, List<PartnerCandidate> candidates) {
        return candidates.stream().min(
            Comparator.comparingDouble((PartnerCandidate candidate) -> distanceKm(restaurantLocation, candidate))
                .thenComparingLong(PartnerCandidate::activeDeliveries)
                .thenComparing(candidate -> candidate.partner().getId()));
    }

    static double distanceKm(GeoPoint restaurantLocation, PartnerCandidate candidate) {
        if (restaurantLocation == null || candidate.location() == null) {
            return Double.POSITIVE_INFINITY;
        }
        return GeoDistance.haversineKm(restaurantLocation, candidate.location());
    }
}
