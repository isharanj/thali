package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.exception.BusinessRuleException;
import com.thali.model.DeliveryAssignment;
import com.thali.model.DeliveryPartnerProfile;
import com.thali.model.DeliveryStatus;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.pattern.observer.DeliveryAssignedEvent;
import com.thali.pattern.strategy.assignment.AssignmentStrategyType;
import com.thali.pattern.strategy.assignment.LeastBusyPartnerStrategy;
import com.thali.pattern.strategy.assignment.NearestPartnerStrategy;
import com.thali.pattern.strategy.assignment.PartnerAssignmentStrategyFactory;
import com.thali.repository.DeliveryAssignmentRepository;
import com.thali.repository.DeliveryAssignmentRepository.PartnerLoad;
import com.thali.repository.DeliveryPartnerProfileRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class DeliveryAssignmentServiceTest {

    @Mock DeliveryAssignmentRepository assignmentRepository;
    @Mock DeliveryPartnerProfileRepository profileRepository;
    @Mock ApplicationEventPublisher eventPublisher;

    private final User owner = withId(new User("owner@example.com", "h", "Ravi", Role.RESTAURANT_OWNER), 7L);
    private final User customer = withId(new User("asha@example.com", "h", "Asha", Role.CUSTOMER), 5L);
    private Restaurant restaurant;
    private Order order;

    @BeforeEach
    void setUp() {
        restaurant = withId(new Restaurant(owner, "Spice Hub", "12 MG Road", "Pune"), 1L);
        restaurant.setLatitude(new BigDecimal("18.5204"));
        restaurant.setLongitude(new BigDecimal("73.8567"));
        order = withId(new Order(customer, restaurant, "4 FC Road"), 42L);
        order.setStatus(OrderStatus.PREPARING);
    }

    private DeliveryAssignmentService serviceUsing(AssignmentStrategyType type) {
        var factory = new PartnerAssignmentStrategyFactory(List.of(new NearestPartnerStrategy(), new LeastBusyPartnerStrategy()), type);
        return new DeliveryAssignmentService(assignmentRepository, profileRepository, factory, eventPublisher);
    }

    private static User rider(long id) {
        return withId(new User("rider" + id + "@example.com", "h", "Rider " + id, Role.DELIVERY_PARTNER), id);
    }

    private static DeliveryPartnerProfile onDuty(User rider, String latitude, String longitude) {
        DeliveryPartnerProfile profile = new DeliveryPartnerProfile(rider);
        profile.update(latitude == null ? null : new BigDecimal(latitude), longitude == null ? null : new BigDecimal(longitude),
            true, LocalDateTime.of(2026, 11, 10, 12, 0));
        return profile;
    }

    private static PartnerLoad load(long partnerId, long active) {
        return new PartnerLoad() {
            @Override public Long getPartnerId() { return partnerId; }
            @Override public long getActiveCount() { return active; }
        };
    }

    private void saveReturnsArgument() {
        when(assignmentRepository.save(any(DeliveryAssignment.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private DeliveryAssignedEvent publishedEvent() {
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(event.capture());
        return (DeliveryAssignedEvent) event.getValue();
    }

    // ---- autoAssign ----

    @Test
    void nearestStrategyOffersTheOrderToTheClosestOnDutyPartner() {
        User near = rider(1);
        User far = rider(2);
        when(assignmentRepository.findByOrderId(42L)).thenReturn(Optional.empty());
        when(profileRepository.findAvailablePartners()).thenReturn(List.of(onDuty(far, "18.5704", "73.8567"), onDuty(near, "18.5304", "73.8567")));
        when(assignmentRepository.countActiveByPartner(anyCollection(), anyCollection())).thenReturn(List.of());
        saveReturnsArgument();

        Optional<DeliveryAssignment> assignment = serviceUsing(AssignmentStrategyType.NEAREST).autoAssign(order);

        assertThat(assignment).get().satisfies(found -> {
            assertThat(found.getPartner()).isSameAs(near);
            assertThat(found.getOrder()).isSameAs(order);
            assertThat(found.getStatus()).isEqualTo(DeliveryStatus.ASSIGNED);
        });
        DeliveryAssignedEvent event = publishedEvent();
        assertThat(event.orderId()).isEqualTo(42L);
        assertThat(event.partnerEmail()).isEqualTo("rider1@example.com");
        assertThat(event.restaurantName()).isEqualTo("Spice Hub");
    }

    @Test
    void leastBusyStrategyOffersTheOrderToThePartnerWithFewestUnfinishedDeliveries() {
        User near = rider(1);
        User far = rider(2);
        when(assignmentRepository.findByOrderId(42L)).thenReturn(Optional.empty());
        when(profileRepository.findAvailablePartners()).thenReturn(List.of(onDuty(near, "18.5304", "73.8567"), onDuty(far, "18.5704", "73.8567")));
        when(assignmentRepository.countActiveByPartner(anyCollection(), anyCollection())).thenReturn(List.of(load(1, 3), load(2, 1)));
        saveReturnsArgument();

        Optional<DeliveryAssignment> assignment = serviceUsing(AssignmentStrategyType.LEAST_BUSY).autoAssign(order);

        assertThat(assignment).get().satisfies(found -> assertThat(found.getPartner()).isSameAs(far)); // busier nearby rider is passed over
    }

    @Test
    void theSameFactsGiveDifferentWinnersUnderTheTwoConfigurations() {
        User near = rider(1);
        User far = rider(2);
        when(assignmentRepository.findByOrderId(42L)).thenReturn(Optional.empty());
        when(profileRepository.findAvailablePartners()).thenReturn(List.of(onDuty(near, "18.5304", "73.8567"), onDuty(far, "18.5704", "73.8567")));
        when(assignmentRepository.countActiveByPartner(anyCollection(), anyCollection())).thenReturn(List.of(load(1, 3)));
        saveReturnsArgument();

        assertThat(serviceUsing(AssignmentStrategyType.NEAREST).autoAssign(order)).get().satisfies(a -> assertThat(a.getPartner()).isSameAs(near));
        assertThat(serviceUsing(AssignmentStrategyType.LEAST_BUSY).autoAssign(order)).get().satisfies(a -> assertThat(a.getPartner()).isSameAs(far));
    }

    @Test
    void partnersWithoutALoadRowCountAsFree() {
        User busy = rider(1);
        User free = rider(2);
        when(assignmentRepository.findByOrderId(42L)).thenReturn(Optional.empty());
        when(profileRepository.findAvailablePartners()).thenReturn(List.of(onDuty(busy, null, null), onDuty(free, null, null)));
        when(assignmentRepository.countActiveByPartner(anyCollection(), anyCollection())).thenReturn(List.of(load(1, 2))); // nothing returned for rider 2
        saveReturnsArgument();

        assertThat(serviceUsing(AssignmentStrategyType.LEAST_BUSY).autoAssign(order)).get()
            .satisfies(a -> assertThat(a.getPartner()).isSameAs(free));
    }

    @Test
    void restaurantWithoutAPositionStillGetsAPartner() {
        restaurant.setLatitude(null);
        restaurant.setLongitude(null);
        User busy = rider(1);
        User free = rider(2);
        when(assignmentRepository.findByOrderId(42L)).thenReturn(Optional.empty());
        when(profileRepository.findAvailablePartners()).thenReturn(List.of(onDuty(busy, "18.53", "73.85"), onDuty(free, "18.57", "73.85")));
        when(assignmentRepository.countActiveByPartner(anyCollection(), anyCollection())).thenReturn(List.of(load(1, 2)));
        saveReturnsArgument();

        assertThat(serviceUsing(AssignmentStrategyType.NEAREST).autoAssign(order)).get()
            .satisfies(a -> assertThat(a.getPartner()).isSameAs(free)); // distance unknown: falls back to least busy
    }

    @Test
    void nobodyOnDutyMeansNoAssignmentAndNoEvent() {
        when(assignmentRepository.findByOrderId(42L)).thenReturn(Optional.empty());
        when(profileRepository.findAvailablePartners()).thenReturn(List.of());

        assertThat(serviceUsing(AssignmentStrategyType.NEAREST).autoAssign(order)).isEmpty();

        verify(assignmentRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void anOrderThatAlreadyHasAPartnerIsLeftAlone() {
        DeliveryAssignment existing = new DeliveryAssignment(order, rider(1));
        when(assignmentRepository.findByOrderId(42L)).thenReturn(Optional.of(existing));

        assertThat(serviceUsing(AssignmentStrategyType.NEAREST).autoAssign(order)).containsSame(existing);

        verify(profileRepository, never()).findAvailablePartners();
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    // ---- reassign ----

    @Test
    void reassignOffersTheOrderToSomeoneElseAndKeepsTheSameRow() {
        User first = rider(1);
        User second = rider(2);
        DeliveryAssignment existing = new DeliveryAssignment(order, first); // still ASSIGNED: nobody accepted
        when(assignmentRepository.findByOrderId(42L)).thenReturn(Optional.of(existing));
        // rider 1 is the nearest, but already holds this offer, so rider 2 must be picked
        when(profileRepository.findAvailablePartners()).thenReturn(List.of(onDuty(first, "18.5304", "73.8567"), onDuty(second, "18.5704", "73.8567")));
        when(assignmentRepository.countActiveByPartner(anyCollection(), anyCollection())).thenReturn(List.of());
        saveReturnsArgument();

        DeliveryAssignment result = serviceUsing(AssignmentStrategyType.NEAREST).reassign(order);

        assertThat(result).isSameAs(existing);
        assertThat(result.getPartner()).isSameAs(second);
        assertThat(result.getStatus()).isEqualTo(DeliveryStatus.ASSIGNED);
        assertThat(publishedEvent().partnerEmail()).isEqualTo("rider2@example.com");
    }

    @Test
    void reassignCreatesTheFirstAssignmentWhenThereWasNone() {
        User only = rider(1);
        when(assignmentRepository.findByOrderId(42L)).thenReturn(Optional.empty());
        when(profileRepository.findAvailablePartners()).thenReturn(List.of(onDuty(only, null, null)));
        when(assignmentRepository.countActiveByPartner(anyCollection(), anyCollection())).thenReturn(List.of());
        saveReturnsArgument();

        DeliveryAssignment result = serviceUsing(AssignmentStrategyType.NEAREST).reassign(order);

        assertThat(result.getPartner()).isSameAs(only);
        assertThat(result.getOrder()).isSameAs(order);
    }

    @Test
    void reassignIsRefusedOnceAPartnerHasAccepted() {
        DeliveryAssignment accepted = new DeliveryAssignment(order, rider(1));
        accepted.setStatus(DeliveryStatus.ACCEPTED);
        when(assignmentRepository.findByOrderId(42L)).thenReturn(Optional.of(accepted));

        assertThatThrownBy(() -> serviceUsing(AssignmentStrategyType.NEAREST).reassign(order))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("already accepted");
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void reassignIsRefusedOutsideThePreparingStage() {
        for (OrderStatus other : List.of(OrderStatus.PLACED, OrderStatus.ACCEPTED, OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERED, OrderStatus.CANCELLED)) {
            order.setStatus(other);

            assertThatThrownBy(() -> serviceUsing(AssignmentStrategyType.NEAREST).reassign(order))
                .as("reassign while %s", other)
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("PREPARING");
        }
    }

    @Test
    void reassignWithNobodyElseAvailableFailsAndKeepsTheCurrentPartner() {
        User first = rider(1);
        DeliveryAssignment existing = new DeliveryAssignment(order, first);
        when(assignmentRepository.findByOrderId(42L)).thenReturn(Optional.of(existing));
        when(profileRepository.findAvailablePartners()).thenReturn(List.of(onDuty(first, null, null))); // only the current partner is on duty

        assertThatThrownBy(() -> serviceUsing(AssignmentStrategyType.NEAREST).reassign(order))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("No delivery partner is available");
        assertThat(existing.getPartner()).isSameAs(first);
        verify(assignmentRepository, never()).save(any());
    }
}
