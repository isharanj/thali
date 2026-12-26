package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.dto.DeliveryAssignmentResponse;
import com.thali.dto.DeliveryProfileRequest;
import com.thali.dto.DeliveryProfileResponse;
import com.thali.exception.ActionNotPermittedException;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.InvalidOrderTransitionException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.DeliveryAssignment;
import com.thali.model.DeliveryPartnerProfile;
import com.thali.model.DeliveryStatus;
import com.thali.model.Order;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.pattern.state.OrderAction;
import com.thali.repository.DeliveryAssignmentRepository;
import com.thali.repository.DeliveryPartnerProfileRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DeliveryServiceTest {

    private static final String EMAIL = "rider@example.com";
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 10, 12, 30);

    @Mock DeliveryAssignmentRepository deliveryAssignmentRepository;
    @Mock DeliveryPartnerProfileRepository profileRepository;
    @Mock UserService userService;
    @Mock OrderStatusService orderStatusService;
    @Mock OrderAssembler orderAssembler;
    @Mock PaymentService paymentService;

    private DeliveryService deliveryService;
    private final User partner = withId(new User(EMAIL, "h", "Rohan", Role.DELIVERY_PARTNER), 5L);
    private Order order;
    private DeliveryAssignment assignment;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        deliveryService = new DeliveryService(deliveryAssignmentRepository, profileRepository, userService, orderStatusService, orderAssembler, paymentService, clock);

        User owner = withId(new User("owner@example.com", "h", "Ravi", Role.RESTAURANT_OWNER), 7L);
        Restaurant restaurant = new Restaurant(owner, "Spice Hub", "12 MG Road", "Pune");
        order = withId(new Order(new User("c@example.com", "h", "Asha", Role.CUSTOMER), restaurant, "4 FC Road, Pune"), 42L);
        assignment = withId(new DeliveryAssignment(order, partner), 9L);
    }

    private void partnerOwnsTheAssignment() {
        when(userService.requireUser(EMAIL)).thenReturn(partner);
        when(deliveryAssignmentRepository.findByOrderIdAndPartnerId(42L, 5L)).thenReturn(Optional.of(assignment));
    }

    // ---- listing ----

    @Test
    void listsOnlyAssignmentsOfTheCallerById() {
        when(userService.requireUser(EMAIL)).thenReturn(partner);
        when(deliveryAssignmentRepository.findByPartnerIdOrderByCreatedAtDesc(5L)).thenReturn(List.of(assignment));

        List<DeliveryAssignmentResponse> result = deliveryService.listOwnAssignments(EMAIL);

        assertThat(result).singleElement().satisfies(response -> {
            assertThat(response.orderId()).isEqualTo(42L);
            assertThat(response.restaurantName()).isEqualTo("Spice Hub");
            assertThat(response.deliveryAddress()).isEqualTo("4 FC Road, Pune");
            assertThat(response.status()).isEqualTo(DeliveryStatus.ASSIGNED);
        });
    }

    // ---- step 1: accept ----

    @Test
    void acceptMovesAnOfferedDeliveryToAcceptedAndStampsTheTime() {
        partnerOwnsTheAssignment();

        deliveryService.accept(EMAIL, 42L);

        assertThat(assignment.getStatus()).isEqualTo(DeliveryStatus.ACCEPTED);
        assertThat(assignment.getAcceptedAt()).isEqualTo(NOW);
        verify(orderStatusService, never()).apply(any(), any(), any(), any()); // accepting does not change the ORDER's status
    }

    @Test
    void acceptTwiceOrAfterPickUpIsRefused() {
        partnerOwnsTheAssignment();
        for (DeliveryStatus notOffered : List.of(DeliveryStatus.ACCEPTED, DeliveryStatus.PICKED_UP, DeliveryStatus.DELIVERED, DeliveryStatus.CANCELLED)) {
            assignment.setStatus(notOffered);

            assertThatThrownBy(() -> deliveryService.accept(EMAIL, 42L))
                .as("accept while %s", notOffered)
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining(notOffered.name());
        }
    }

    @Test
    void acceptingSomeoneElsesDeliveryIsNotFound() {
        when(userService.requireUser(EMAIL)).thenReturn(partner);
        when(deliveryAssignmentRepository.findByOrderIdAndPartnerId(42L, 5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> deliveryService.accept(EMAIL, 42L)).isInstanceOf(ResourceNotFoundException.class);
    }

    // ---- step 2: pick up ----

    @Test
    void pickUpNeedsAcceptanceFirst() {
        partnerOwnsTheAssignment(); // still ASSIGNED

        assertThatThrownBy(() -> deliveryService.pickUp(EMAIL, 42L))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessage("Accept the delivery before picking it up");
        verify(orderStatusService, never()).apply(any(), any(), any(), any());
    }

    @Test
    void pickUpMovesTheOrderAndTheAssignment() {
        partnerOwnsTheAssignment();
        assignment.setStatus(DeliveryStatus.ACCEPTED);

        deliveryService.pickUp(EMAIL, 42L);

        verify(orderStatusService).apply(order, OrderAction.PICK_UP, partner, "Picked up by Rohan");
        assertThat(assignment.getStatus()).isEqualTo(DeliveryStatus.PICKED_UP);
        assertThat(assignment.getPickedUpAt()).isEqualTo(NOW);
    }

    @Test
    void pickUpTwiceIsRefused() {
        partnerOwnsTheAssignment();
        assignment.setStatus(DeliveryStatus.PICKED_UP);

        assertThatThrownBy(() -> deliveryService.pickUp(EMAIL, 42L))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("PICKED_UP");
        verify(orderStatusService, never()).apply(any(), any(), any(), any());
    }

    @Test
    void pickUpBeforeTheOrderIsBeingPreparedLeavesTheAssignmentUntouched() {
        partnerOwnsTheAssignment();
        assignment.setStatus(DeliveryStatus.ACCEPTED);
        doThrow(new InvalidOrderTransitionException("Cannot pick up an order that is ACCEPTED."))
            .when(orderStatusService).apply(order, OrderAction.PICK_UP, partner, "Picked up by Rohan");

        assertThatThrownBy(() -> deliveryService.pickUp(EMAIL, 42L)).isInstanceOf(InvalidOrderTransitionException.class);
        assertThat(assignment.getStatus()).isEqualTo(DeliveryStatus.ACCEPTED);
        assertThat(assignment.getPickedUpAt()).isNull();
    }

    // ---- step 3: deliver ----

    @Test
    void markDeliveredMovesTheOrderAndCompletesTheAssignment() {
        partnerOwnsTheAssignment();
        assignment.setStatus(DeliveryStatus.PICKED_UP);

        deliveryService.markDelivered(EMAIL, 42L);

        verify(orderStatusService).apply(order, OrderAction.DELIVER, partner, "Delivered by Rohan");
        assertThat(assignment.getStatus()).isEqualTo(DeliveryStatus.DELIVERED);
        assertThat(assignment.getDeliveredAt()).isEqualTo(NOW);
        verify(paymentService).onDelivered(order); // cash on delivery is collected now
    }

    @Test
    void theRidersPositionIsForgottenAtTheDoor() {
        partnerOwnsTheAssignment();
        assignment.setStatus(DeliveryStatus.PICKED_UP);
        org.springframework.test.util.ReflectionTestUtils.setField(assignment, "riderLatitude", new BigDecimal("18.5"));
        org.springframework.test.util.ReflectionTestUtils.setField(assignment, "riderLongitude", new BigDecimal("73.8"));
        org.springframework.test.util.ReflectionTestUtils.setField(assignment, "riderLocatedAt", NOW);

        deliveryService.markDelivered(EMAIL, 42L);

        assertThat(assignment.getRiderLatitude()).isNull();
        assertThat(assignment.getRiderLongitude()).isNull();
        assertThat(assignment.getRiderLocatedAt()).isNull();
    }

    @Test
    void cashIsNotMarkedCollectedIfTheDeliveryIsRefused() {
        partnerOwnsTheAssignment();
        assignment.setStatus(DeliveryStatus.PICKED_UP);
        doThrow(new InvalidOrderTransitionException("Cannot deliver an order that is PREPARING."))
            .when(orderStatusService).apply(order, OrderAction.DELIVER, partner, "Delivered by Rohan");

        assertThatThrownBy(() -> deliveryService.markDelivered(EMAIL, 42L)).isInstanceOf(InvalidOrderTransitionException.class);
        verify(paymentService, never()).onDelivered(any());
    }

    @Test
    void markDeliveredOnSomeoneElsesOrderIsNotFound() {
        when(userService.requireUser(EMAIL)).thenReturn(partner);
        when(deliveryAssignmentRepository.findByOrderIdAndPartnerId(42L, 5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> deliveryService.markDelivered(EMAIL, 42L)).isInstanceOf(ResourceNotFoundException.class);
        verify(orderStatusService, never()).apply(any(), any(), any(), any());
    }

    @Test
    void markDeliveredInTheWrongStateLeavesTheAssignmentUntouched() {
        partnerOwnsTheAssignment();
        assignment.setStatus(DeliveryStatus.ACCEPTED);
        doThrow(new InvalidOrderTransitionException("Cannot deliver an order that is PREPARING."))
            .when(orderStatusService).apply(order, OrderAction.DELIVER, partner, "Delivered by Rohan");

        assertThatThrownBy(() -> deliveryService.markDelivered(EMAIL, 42L)).isInstanceOf(InvalidOrderTransitionException.class);
        assertThat(assignment.getStatus()).isEqualTo(DeliveryStatus.ACCEPTED);
        assertThat(assignment.getDeliveredAt()).isNull();
    }

    @Test
    void aRoleProblemFromTheStateMachineIsPassedThrough() {
        partnerOwnsTheAssignment();
        assignment.setStatus(DeliveryStatus.PICKED_UP);
        doThrow(new ActionNotPermittedException("Only DELIVERY_PARTNER can deliver an order."))
            .when(orderStatusService).apply(order, OrderAction.DELIVER, partner, "Delivered by Rohan");

        assertThatThrownBy(() -> deliveryService.markDelivered(EMAIL, 42L)).isInstanceOf(ActionNotPermittedException.class);
    }

    // ---- the partner's profile (position and on-duty switch) ----

    @Test
    void profileOfAPartnerWhoNeverSetOneIsOffDuty() {
        when(userService.requireUser(EMAIL)).thenReturn(partner);
        when(profileRepository.findByUserId(5L)).thenReturn(Optional.empty());

        DeliveryProfileResponse profile = deliveryService.getProfile(EMAIL);

        assertThat(profile.available()).isFalse();
        assertThat(profile.latitude()).isNull();
    }

    @Test
    void firstUpdateCreatesTheProfileAndStampsTheTime() {
        when(userService.requireUser(EMAIL)).thenReturn(partner);
        when(profileRepository.findByUserId(5L)).thenReturn(Optional.empty());
        when(profileRepository.save(any(DeliveryPartnerProfile.class))).thenAnswer(invocation -> invocation.getArgument(0));

        DeliveryProfileResponse profile = deliveryService.updateProfile(EMAIL,
            new DeliveryProfileRequest(new BigDecimal("18.5204"), new BigDecimal("73.8567"), true));

        assertThat(profile.available()).isTrue();
        assertThat(profile.latitude()).isEqualByComparingTo("18.5204");
        assertThat(profile.longitude()).isEqualByComparingTo("73.8567");
        assertThat(profile.locationUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void laterUpdatesChangeTheSameProfile() {
        DeliveryPartnerProfile existing = new DeliveryPartnerProfile(partner);
        existing.update(new BigDecimal("18.0"), new BigDecimal("73.0"), true, NOW.minusHours(1));
        when(userService.requireUser(EMAIL)).thenReturn(partner);
        when(profileRepository.findByUserId(5L)).thenReturn(Optional.of(existing));
        when(profileRepository.save(existing)).thenReturn(existing);

        DeliveryProfileResponse profile = deliveryService.updateProfile(EMAIL,
            new DeliveryProfileRequest(new BigDecimal("18.6"), new BigDecimal("73.9"), false));

        assertThat(existing.isAvailable()).isFalse();
        assertThat(profile.latitude()).isEqualByComparingTo("18.6");
        assertThat(profile.locationUpdatedAt()).isEqualTo(NOW);
    }
}
