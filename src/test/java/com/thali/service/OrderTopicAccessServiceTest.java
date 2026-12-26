package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.model.DeliveryAssignment;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.DeliveryAssignmentRepository;
import com.thali.repository.OrderRepository;
import com.thali.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderTopicAccessServiceTest {

    @Mock UserRepository userRepository;
    @Mock OrderRepository orderRepository;
    @Mock DeliveryAssignmentRepository deliveryAssignmentRepository;
    @InjectMocks OrderTopicAccessService service;

    private User user(Role role) {
        return withId(new User("someone@example.com", "h", "Someone", role), 5L);
    }

    @Test
    void aCustomerMayWatchOnlyTheirOwnOrder() {
        when(userRepository.findByEmail("someone@example.com")).thenReturn(Optional.of(user(Role.CUSTOMER)));
        when(orderRepository.existsByIdAndCustomerId(42L, 5L)).thenReturn(true);
        when(orderRepository.existsByIdAndCustomerId(43L, 5L)).thenReturn(false);

        assertThat(service.canWatch("someone@example.com", 42L)).isTrue();
        assertThat(service.canWatch("someone@example.com", 43L)).isFalse();
    }

    @Test
    void anOwnerMayWatchOrdersOfTheirRestaurants() {
        when(userRepository.findByEmail("someone@example.com")).thenReturn(Optional.of(user(Role.RESTAURANT_OWNER)));
        when(orderRepository.existsByIdAndRestaurantOwnerId(42L, 5L)).thenReturn(true);
        when(orderRepository.existsByIdAndRestaurantOwnerId(43L, 5L)).thenReturn(false);

        assertThat(service.canWatch("someone@example.com", 42L)).isTrue();
        assertThat(service.canWatch("someone@example.com", 43L)).isFalse();
    }

    @Test
    void aDeliveryPartnerMayWatchOrdersAssignedToThem() {
        when(userRepository.findByEmail("someone@example.com")).thenReturn(Optional.of(user(Role.DELIVERY_PARTNER)));
        when(deliveryAssignmentRepository.findByOrderIdAndPartnerId(42L, 5L)).thenReturn(Optional.of(org.mockito.Mockito.mock(DeliveryAssignment.class)));
        when(deliveryAssignmentRepository.findByOrderIdAndPartnerId(43L, 5L)).thenReturn(Optional.empty());

        assertThat(service.canWatch("someone@example.com", 42L)).isTrue();
        assertThat(service.canWatch("someone@example.com", 43L)).isFalse();
    }

    @Test
    void anAdminMayNotWatchAnyOrder() {
        when(userRepository.findByEmail("someone@example.com")).thenReturn(Optional.of(user(Role.ADMIN)));

        assertThat(service.canWatch("someone@example.com", 42L)).isFalse();
        verify(orderRepository, never()).existsByIdAndCustomerId(anyLong(), anyLong());
    }

    @Test
    void aDeactivatedUserMayNotWatchAnything() {
        User deactivated = user(Role.CUSTOMER);
        deactivated.setActive(false);
        when(userRepository.findByEmail("someone@example.com")).thenReturn(Optional.of(deactivated));

        assertThat(service.canWatch("someone@example.com", 42L)).isFalse();
        verify(orderRepository, never()).existsByIdAndCustomerId(anyLong(), anyLong());
    }

    @Test
    void onlyTheCustomerMayFollowTheRider() {
        for (Role role : Role.values()) {
            when(userRepository.findByEmail("someone@example.com")).thenReturn(Optional.of(user(role)));
            org.mockito.Mockito.lenient().when(orderRepository.existsByIdAndCustomerId(42L, 5L)).thenReturn(true);

            assertThat(service.canFollowRider("someone@example.com", 42L)).as(role.name()).isEqualTo(role == Role.CUSTOMER);
        }
        verify(orderRepository, never()).existsByIdAndRestaurantOwnerId(anyLong(), anyLong());
    }

    @Test
    void aCustomerMayNotFollowTheRiderOfSomeoneElsesOrderNorWhenDeactivated() {
        User customer = user(Role.CUSTOMER);
        when(userRepository.findByEmail("someone@example.com")).thenReturn(Optional.of(customer));
        when(orderRepository.existsByIdAndCustomerId(43L, 5L)).thenReturn(false);
        assertThat(service.canFollowRider("someone@example.com", 43L)).isFalse();

        customer.setActive(false);
        assertThat(service.canFollowRider("someone@example.com", 42L)).isFalse();
    }

    @Test
    void anUnknownUserMayNotWatchAnything() {
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        assertThat(service.canWatch("ghost@example.com", 42L)).isFalse();
    }
}
