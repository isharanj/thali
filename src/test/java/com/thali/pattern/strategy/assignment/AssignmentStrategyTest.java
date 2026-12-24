package com.thali.pattern.strategy.assignment;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.thali.model.Role;
import com.thali.model.User;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class AssignmentStrategyTest {

    /** The restaurant, in Pune. */
    private static final GeoPoint RESTAURANT = new GeoPoint(18.5204, 73.8567);
    /** About 1.1 km north of the restaurant. */
    private static final GeoPoint NEAR = new GeoPoint(18.5304, 73.8567);
    /** About 5.6 km north of the restaurant. */
    private static final GeoPoint FAR = new GeoPoint(18.5704, 73.8567);

    private static PartnerCandidate partner(long id, GeoPoint location, long active) {
        User user = withId(new User("rider" + id + "@example.com", "h", "Rider " + id, Role.DELIVERY_PARTNER), id);
        return new PartnerCandidate(user, location, active);
    }

    private static long idOf(Optional<PartnerCandidate> chosen) {
        return chosen.orElseThrow().partner().getId();
    }

    /** Whatever order candidates arrive in, the choice must be the same. */
    private static void assertSameChoiceInAnyOrder(PartnerAssignmentStrategy strategy, GeoPoint restaurant,
                                                   List<PartnerCandidate> candidates, long expectedId) {
        List<PartnerCandidate> shuffled = new ArrayList<>(candidates);
        for (int round = 0; round < 6; round++) {
            Collections.rotate(shuffled, 1);
            assertThat(idOf(strategy.choose(restaurant, shuffled))).isEqualTo(expectedId);
        }
        Collections.reverse(shuffled);
        assertThat(idOf(strategy.choose(restaurant, shuffled))).isEqualTo(expectedId);
    }

    // ---- distance ----

    @Nested
    class Distance {

        @Test
        void samePointIsZero() {
            assertThat(GeoDistance.haversineKm(RESTAURANT, RESTAURANT)).isZero();
        }

        @Test
        void oneDegreeOfLongitudeAtTheEquatorIs111Kilometres() {
            // 2 x pi x 6371.0088 / 360
            assertThat(GeoDistance.haversineKm(new GeoPoint(0, 0), new GeoPoint(0, 1))).isCloseTo(111.195, within(0.01));
        }

        @Test
        void aQuarterAndAHalfOfTheWayRoundTheEquator() {
            assertThat(GeoDistance.haversineKm(new GeoPoint(0, 0), new GeoPoint(0, 90))).isCloseTo(10007.54, within(0.1)); // pi x R / 2
            assertThat(GeoDistance.haversineKm(new GeoPoint(0, 0), new GeoPoint(0, 180))).isCloseTo(20015.09, within(0.1)); // pi x R
        }

        @Test
        void poleToEquatorIsAQuarterOfTheWayRound() {
            assertThat(GeoDistance.haversineKm(new GeoPoint(90, 0), new GeoPoint(0, 0))).isCloseTo(10007.54, within(0.1));
        }

        @Test
        void distanceIsTheSameBothWays() {
            GeoPoint pune = new GeoPoint(18.5204, 73.8567);
            GeoPoint mumbai = new GeoPoint(19.0760, 72.8777);

            assertThat(GeoDistance.haversineKm(pune, mumbai)).isEqualTo(GeoDistance.haversineKm(mumbai, pune));
        }

        @Test
        void knownCityPairsAreCloseToTheirPublishedDistances() {
            GeoPoint pune = new GeoPoint(18.5204, 73.8567);
            GeoPoint mumbai = new GeoPoint(19.0760, 72.8777);
            GeoPoint london = new GeoPoint(51.5074, -0.1278);
            GeoPoint paris = new GeoPoint(48.8566, 2.3522);

            assertThat(GeoDistance.haversineKm(pune, mumbai)).isBetween(115.0, 125.0);
            assertThat(GeoDistance.haversineKm(london, paris)).isBetween(342.0, 345.0);
        }

        @Test
        void theFixtureDistancesAreWhatTheTestsBelowAssume() {
            assertThat(GeoDistance.haversineKm(RESTAURANT, NEAR)).isCloseTo(1.11, within(0.02));
            assertThat(GeoDistance.haversineKm(RESTAURANT, FAR)).isCloseTo(5.56, within(0.02));
        }
    }

    // ---- NEAREST ----

    @Nested
    class Nearest {

        private final NearestPartnerStrategy strategy = new NearestPartnerStrategy();

        @Test
        void choosesTheClosestPartnerWhateverTheirOrder() {
            List<PartnerCandidate> candidates = List.of(partner(1, FAR, 0), partner(2, NEAR, 5), partner(3, new GeoPoint(18.60, 73.86), 0));

            assertSameChoiceInAnyOrder(strategy, RESTAURANT, candidates, 2); // closeness beats being less busy
        }

        @Test
        void closerWinsEvenIfMuchBusier() {
            assertThat(idOf(strategy.choose(RESTAURANT, List.of(partner(1, NEAR, 9), partner(2, FAR, 0))))).isEqualTo(1);
        }

        @Test
        void tieOnDistanceGoesToTheLessBusyPartner() {
            assertSameChoiceInAnyOrder(strategy, RESTAURANT, List.of(partner(1, NEAR, 2), partner(2, NEAR, 0), partner(3, NEAR, 1)), 2);
        }

        @Test
        void tieOnDistanceAndLoadGoesToTheLowerId() {
            assertSameChoiceInAnyOrder(strategy, RESTAURANT, List.of(partner(7, NEAR, 1), partner(3, NEAR, 1), partner(5, NEAR, 1)), 3);
        }

        @Test
        void aPartnerWithAKnownPositionBeatsOneWithoutEvenIfFarAndBusy() {
            assertThat(idOf(strategy.choose(RESTAURANT, List.of(partner(1, null, 0), partner(2, FAR, 9))))).isEqualTo(2);
        }

        @Test
        void ifNobodyHasAPositionTheLeastBusyIsChosen() {
            assertSameChoiceInAnyOrder(strategy, RESTAURANT, List.of(partner(1, null, 3), partner(2, null, 1), partner(3, null, 2)), 2);
        }

        @Test
        void ifTheRestaurantHasNoPositionItFallsBackToLeastBusy() {
            // distances cannot be measured at all, so the nearer partner has no advantage
            assertSameChoiceInAnyOrder(strategy, null, List.of(partner(1, NEAR, 3), partner(2, FAR, 1)), 2);
        }

        @Test
        void aSingleCandidateIsChosen() {
            assertThat(idOf(strategy.choose(RESTAURANT, List.of(partner(4, null, 8))))).isEqualTo(4);
        }

        @Test
        void noCandidatesMeansNoChoice() {
            assertThat(strategy.choose(RESTAURANT, List.of())).isEmpty();
        }

        @Test
        void reportsItsType() {
            assertThat(strategy.type()).isEqualTo(AssignmentStrategyType.NEAREST);
        }
    }

    // ---- LEAST_BUSY ----

    @Nested
    class LeastBusy {

        private final LeastBusyPartnerStrategy strategy = new LeastBusyPartnerStrategy();

        @Test
        void choosesTheFewestUnfinishedDeliveriesWhateverTheirOrder() {
            List<PartnerCandidate> candidates = List.of(partner(1, NEAR, 3), partner(2, FAR, 1), partner(3, NEAR, 2));

            assertSameChoiceInAnyOrder(strategy, RESTAURANT, candidates, 2); // fewest wins even though FAR
        }

        @Test
        void tieOnLoadGoesToTheNearerPartner() {
            assertSameChoiceInAnyOrder(strategy, RESTAURANT, List.of(partner(1, FAR, 1), partner(2, NEAR, 1), partner(3, FAR, 1)), 2);
        }

        @Test
        void tieOnLoadWithUnknownPositionsPrefersTheOneWhoseDistanceIsKnown() {
            assertThat(idOf(strategy.choose(RESTAURANT, List.of(partner(1, null, 1), partner(2, FAR, 1))))).isEqualTo(2);
        }

        @Test
        void tieOnLoadAndDistanceGoesToTheLowerId() {
            assertSameChoiceInAnyOrder(strategy, RESTAURANT, List.of(partner(9, NEAR, 0), partner(4, NEAR, 0), partner(6, NEAR, 0)), 4);
            assertSameChoiceInAnyOrder(strategy, null, List.of(partner(9, null, 0), partner(4, null, 0)), 4);
        }

        @Test
        void aFreePartnerBeatsABusyOneRegardlessOfDistance() {
            assertThat(idOf(strategy.choose(RESTAURANT, List.of(partner(1, NEAR, 1), partner(2, FAR, 0))))).isEqualTo(2);
        }

        @Test
        void noCandidatesMeansNoChoice() {
            assertThat(strategy.choose(RESTAURANT, List.of())).isEmpty();
        }

        @Test
        void reportsItsType() {
            assertThat(strategy.type()).isEqualTo(AssignmentStrategyType.LEAST_BUSY);
        }
    }

    // ---- the two strategies really differ ----

    @Test
    void sameCandidatesDifferentStrategyDifferentWinner() {
        List<PartnerCandidate> candidates = List.of(partner(1, NEAR, 4), partner(2, FAR, 0));

        assertThat(idOf(new NearestPartnerStrategy().choose(RESTAURANT, candidates))).isEqualTo(1);
        assertThat(idOf(new LeastBusyPartnerStrategy().choose(RESTAURANT, candidates))).isEqualTo(2);
    }

    // ---- choosing the strategy by configuration ----

    @Nested
    class Factory {

        private final List<PartnerAssignmentStrategy> all = List.of(new NearestPartnerStrategy(), new LeastBusyPartnerStrategy());

        @Test
        void configurationSelectsNearest() {
            assertThat(new PartnerAssignmentStrategyFactory(all, AssignmentStrategyType.NEAREST).current())
                .isInstanceOf(NearestPartnerStrategy.class);
        }

        @Test
        void configurationSelectsLeastBusy() {
            assertThat(new PartnerAssignmentStrategyFactory(all, AssignmentStrategyType.LEAST_BUSY).current())
                .isInstanceOf(LeastBusyPartnerStrategy.class);
        }

        @Test
        void aStrategyCanAlsoBeLookedUpByType() {
            PartnerAssignmentStrategyFactory factory = new PartnerAssignmentStrategyFactory(all, AssignmentStrategyType.NEAREST);

            assertThat(factory.strategyFor(AssignmentStrategyType.LEAST_BUSY)).isInstanceOf(LeastBusyPartnerStrategy.class);
        }

        @Test
        void startupFailsIfAStrategyClassIsMissing() {
            assertThatThrownBy(() -> new PartnerAssignmentStrategyFactory(List.of(new NearestPartnerStrategy()), AssignmentStrategyType.NEAREST))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LEAST_BUSY");
        }

        @Test
        void startupFailsIfTwoClassesClaimTheSameType() {
            List<PartnerAssignmentStrategy> twice = List.of(new NearestPartnerStrategy(), new NearestPartnerStrategy(), new LeastBusyPartnerStrategy());

            assertThatThrownBy(() -> new PartnerAssignmentStrategyFactory(twice, AssignmentStrategyType.NEAREST))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("NEAREST");
        }

        @Test
        void theConfigurationValuesAreExactlyTheTwoDocumentedOnes() {
            assertThat(AssignmentStrategyType.values()).containsExactly(AssignmentStrategyType.NEAREST, AssignmentStrategyType.LEAST_BUSY);
            assertThat(AssignmentStrategyType.valueOf("NEAREST")).isEqualTo(AssignmentStrategyType.NEAREST);
            assertThatThrownBy(() -> AssignmentStrategyType.valueOf("RANDOM")).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
