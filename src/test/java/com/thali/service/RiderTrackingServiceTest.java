package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.dto.MapPoint;
import com.thali.dto.RiderPosition;
import com.thali.dto.RiderPositionRequest;
import com.thali.dto.TrackingResponse;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.Address;
import com.thali.model.DeliveryAssignment;
import com.thali.model.DeliveryStatus;
import com.thali.model.Order;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.pattern.observer.RiderMovedEvent;
import com.thali.repository.DeliveryAssignmentRepository;
import com.thali.repository.OrderRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class RiderTrackingServiceTest {

    private static final String RIDER = "rider@example.com";
    private static final String CUSTOMER = "asha@example.com";
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 26, 12, 30);
    private static final BigDecimal LATITUDE = new BigDecimal("18.520400");
    private static final BigDecimal LONGITUDE = new BigDecimal("73.856700");

    @Mock DeliveryAssignmentRepository assignmentRepository;
    @Mock OrderRepository orderRepository;
    @Mock UserService userService;
    @Mock ApplicationEventPublisher eventPublisher;

    private RiderTrackingService service;
    private final User rider = withId(new User(RIDER, "h", "Rohan", Role.DELIVERY_PARTNER), 5L);
    private final User customer = withId(new User(CUSTOMER, "h", "Asha", Role.CUSTOMER), 6L);
    private Restaurant restaurant;
    private Order order;
    private DeliveryAssignment assignment;

    @BeforeEach
    void setUp() {
        service = new RiderTrackingService(assignmentRepository, orderRepository, userService, eventPublisher,
            Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        restaurant = new Restaurant(new User("o@example.com", "h", "Ravi", Role.RESTAURANT_OWNER), "Spice Hub", "12 MG Road", "Pune");
        order = withId(new Order(customer, restaurant, "4 FC Road, Pune"), 42L);
        assignment = withId(new DeliveryAssignment(order, rider), 9L);
    }

    // ---- the rider reports a position ----

    @Test
    void aPositionIsSavedAndAnnounced() {
        when(userService.requireUser(RIDER)).thenReturn(rider);
        when(assignmentRepository.findByOrderIdAndPartnerId(42L, 5L)).thenReturn(Optional.of(assignment));
        when(assignmentRepository.moveRider(9L, LATITUDE, LONGITUDE, NOW)).thenReturn(1);

        service.reportPosition(RIDER, 42L, new RiderPositionRequest(LATITUDE, LONGITUDE));

        verify(eventPublisher).publishEvent(new RiderMovedEvent(42L, LATITUDE, LONGITUDE, NOW));
    }

    @Test
    void aPositionIsRefusedAndNotAnnouncedWhenTheOrderIsNotOnItsWay() {
        when(userService.requireUser(RIDER)).thenReturn(rider);
        when(assignmentRepository.findByOrderIdAndPartnerId(42L, 5L)).thenReturn(Optional.of(assignment));
        when(assignmentRepository.moveRider(9L, LATITUDE, LONGITUDE, NOW)).thenReturn(0); // the UPDATE found no picked-up delivery

        assertThatThrownBy(() -> service.reportPosition(RIDER, 42L, new RiderPositionRequest(LATITUDE, LONGITUDE)))
            .isInstanceOf(BusinessRuleException.class).hasMessageContaining("on its way");
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void someoneElsesDeliveryIsNotFound() {
        when(userService.requireUser(RIDER)).thenReturn(rider);
        when(assignmentRepository.findByOrderIdAndPartnerId(42L, 5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reportPosition(RIDER, 42L, new RiderPositionRequest(LATITUDE, LONGITUDE)))
            .isInstanceOf(ResourceNotFoundException.class);
        verify(assignmentRepository, never()).moveRider(any(), any(), any(), any());
    }

    // ---- the customer looks at the map ----

    private void customerOwnsTheOrder() {
        when(userService.requireUser(CUSTOMER)).thenReturn(customer);
        when(orderRepository.findByIdAndCustomerId(42L, 6L)).thenReturn(Optional.of(order));
        when(assignmentRepository.findByOrderId(42L)).thenReturn(Optional.of(assignment));
    }

    private void riderWasSeen() {
        ReflectionTestUtils.setField(assignment, "riderLatitude", LATITUDE);
        ReflectionTestUtils.setField(assignment, "riderLongitude", LONGITUDE);
        ReflectionTestUtils.setField(assignment, "riderLocatedAt", NOW);
    }

    @Test
    void theMapShowsRestaurantAddressAndRiderWhileTheOrderIsOnItsWay() {
        customerOwnsTheOrder();
        riderWasSeen();
        assignment.setStatus(DeliveryStatus.PICKED_UP);
        restaurant.setLatitude(new BigDecimal("18.5"));
        restaurant.setLongitude(new BigDecimal("73.8"));
        Address home = new Address(customer, "Home", "4 FC Road", "Pune", "411004");
        home.setLatitude(new BigDecimal("18.6"));
        home.setLongitude(new BigDecimal("73.9"));
        order.setDeliveryAddress(home);

        TrackingResponse map = service.track(CUSTOMER, 42L);

        assertThat(map.restaurant()).isEqualTo(new MapPoint(new BigDecimal("18.5"), new BigDecimal("73.8")));
        assertThat(map.destination()).isEqualTo(new MapPoint(new BigDecimal("18.6"), new BigDecimal("73.9")));
        assertThat(map.rider()).isEqualTo(new RiderPosition(LATITUDE, LONGITUDE, NOW));
    }

    @Test
    void theRiderIsHiddenBeforePickUpAndAfterDelivery() {
        customerOwnsTheOrder();
        riderWasSeen();
        for (DeliveryStatus status : DeliveryStatus.values()) {
            assignment.setStatus(status);

            assertThat(service.track(CUSTOMER, 42L).rider() != null).as("visible while %s", status).isEqualTo(status == DeliveryStatus.PICKED_UP);
        }
    }

    @Test
    void missingMapPositionsAreSimplyLeftOut() {
        customerOwnsTheOrder(); // no saved address, no coordinates, no rider position yet
        assignment.setStatus(DeliveryStatus.PICKED_UP);

        assertThat(service.track(CUSTOMER, 42L)).isEqualTo(new TrackingResponse(null, null, null));
    }

    @Test
    void someoneElsesOrderIsNotFound() {
        when(userService.requireUser(CUSTOMER)).thenReturn(customer);
        when(orderRepository.findByIdAndCustomerId(42L, 6L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.track(CUSTOMER, 42L)).isInstanceOf(ResourceNotFoundException.class);
    }
}
