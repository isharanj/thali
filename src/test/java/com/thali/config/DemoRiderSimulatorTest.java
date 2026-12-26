package com.thali.config;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.dto.RiderPositionRequest;
import com.thali.exception.BusinessRuleException;
import com.thali.model.Address;
import com.thali.model.DeliveryAssignment;
import com.thali.model.Order;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.pattern.strategy.assignment.GeoDistance;
import com.thali.pattern.strategy.assignment.GeoPoint;
import com.thali.repository.DeliveryAssignmentRepository;
import com.thali.service.RiderTrackingService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.annotation.Profile;

@ExtendWith(MockitoExtension.class)
class DemoRiderSimulatorTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 26, 12, 30);
    private static final GeoPoint START = new GeoPoint(18.50, 73.80);
    private static final GeoPoint END = new GeoPoint(18.54, 73.88);

    @Mock DeliveryAssignmentRepository assignmentRepository;
    @Mock RiderTrackingService trackingService;

    private DemoRiderSimulator simulator;
    private Restaurant restaurant;

    @BeforeEach
    void setUp() {
        simulator = new DemoRiderSimulator(assignmentRepository, trackingService, Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        restaurant = new Restaurant(new User("o@example.com", "h", "Ravi", Role.RESTAURANT_OWNER), "Spice Hub", "12 MG Road", "Pune");
        restaurant.setLatitude(BigDecimal.valueOf(START.latitude()));
        restaurant.setLongitude(BigDecimal.valueOf(START.longitude()));
    }

    private DeliveryAssignment ride(long orderId, int secondsAgo, boolean addressHasPosition) {
        User customer = new User("c@example.com", "h", "Asha", Role.CUSTOMER);
        Order order = withId(new Order(customer, restaurant, "Home"), orderId);
        Address address = new Address(customer, "Home", "4 FC Road", "Pune", "411004");
        if (addressHasPosition) {
            address.setLatitude(BigDecimal.valueOf(END.latitude()));
            address.setLongitude(BigDecimal.valueOf(END.longitude()));
        }
        order.setDeliveryAddress(address);
        DeliveryAssignment assignment = new DeliveryAssignment(order, new User(DemoDataSeeder.PARTNER_EMAIL, "h", "Demo Rider", Role.DELIVERY_PARTNER));
        assignment.setPickedUpAt(NOW.minusSeconds(secondsAgo));
        return assignment;
    }

    private void onTheRoad(DeliveryAssignment... rides) {
        when(assignmentRepository.findRidesStartedSince(DemoDataSeeder.PARTNER_EMAIL, NOW.minusSeconds(100))).thenReturn(List.of(rides));
    }

    private GeoPoint reported(long orderId) {
        ArgumentCaptor<RiderPositionRequest> position = ArgumentCaptor.forClass(RiderPositionRequest.class);
        verify(trackingService).reportPosition(eq(DemoDataSeeder.PARTNER_EMAIL), eq(orderId), position.capture());
        return new GeoPoint(position.getValue().latitude().doubleValue(), position.getValue().longitude().doubleValue());
    }

    @Test
    void severalRidesMoveAtTheSameTimeEachByItsOwnClock() {
        onTheRoad(ride(1, 0, true), ride(2, 45, true), ride(3, 95, true));

        simulator.moveDemoRider();

        assertThat(reported(1)).isEqualTo(START);
        assertThat(reported(2).longitude()).isStrictlyBetween(START.longitude(), END.longitude());
        assertThat(reported(3)).isEqualTo(END); // past 90 seconds: waiting at the door
    }

    @Test
    void anAddressWithoutAMapPositionGetsARideNearTheRestaurant() {
        onTheRoad(ride(1, 90, false));

        simulator.moveDemoRider();

        assertThat(GeoDistance.haversineKm(START, reported(1))).isBetween(1.0, 3.0);
    }

    @Test
    void aRestaurantWithoutAMapPositionIsSkipped() {
        restaurant.setLatitude(null);
        onTheRoad(ride(1, 10, true));

        simulator.moveDemoRider();

        verify(trackingService, never()).reportPosition(any(), any(), any());
    }

    @Test
    void anOrderDeliveredInTheMeantimeDoesNotStopTheOtherRides() {
        onTheRoad(ride(1, 10, true), ride(2, 10, true));
        doThrow(new BusinessRuleException("not on its way")).when(trackingService).reportPosition(any(), eq(1L), any());

        assertThatCode(simulator::moveDemoRider).doesNotThrowAnyException();

        reported(2);
    }

    @Test
    void theRouteStartsAtTheRestaurantEndsAtTheDoorAndNeverJumps() {
        GeoPoint previous = DemoRiderSimulator.positionAt(START, END, 0);
        assertThat(previous).isEqualTo(START);
        double ridden = 0;
        for (int step = 1; step <= 100; step++) {
            GeoPoint next = DemoRiderSimulator.positionAt(START, END, step / 100.0);
            double km = GeoDistance.haversineKm(previous, next);
            assertThat(km).as("step %d", step).isLessThan(0.2);
            ridden += km;
            previous = next;
        }
        assertThat(previous.latitude()).isCloseTo(END.latitude(), within(1e-9));
        assertThat(previous.longitude()).isCloseTo(END.longitude(), within(1e-9));
        assertThat(ridden).isGreaterThan(GeoDistance.haversineKm(START, END)); // it turns corners
    }

    @Test
    void aCustomerNextDoorIsNoProblem() {
        assertThat(DemoRiderSimulator.positionAt(START, START, 0.5)).isEqualTo(START);
    }

    @Test
    void itOnlyExistsInTheDemo() {
        assertThat(DemoRiderSimulator.class.getAnnotation(Profile.class).value()).containsExactly("demo");
        assertThat(DemoAddressSeeder.class.getAnnotation(Profile.class).value()).containsExactly("demo");
    }
}
