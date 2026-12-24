package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.dto.OrderResponse;
import com.thali.dto.OrderSummaryResponse;
import com.thali.dto.PageResponse;
import com.thali.exception.InvalidOrderTransitionException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.Order;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.pattern.state.OrderAction;
import com.thali.repository.OrderRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final String EMAIL = "asha@example.com";

    @Mock OrderRepository orderRepository;
    @Mock UserService userService;
    @Mock OrderStatusService orderStatusService;
    @Mock OrderAssembler orderAssembler;
    @InjectMocks OrderService orderService;

    private final User customer = withId(new User(EMAIL, "h", "Asha", Role.CUSTOMER), 5L);
    private final User owner = withId(new User("owner@example.com", "h", "Ravi", Role.RESTAURANT_OWNER), 7L);
    private final Restaurant restaurant = withId(new Restaurant(owner, "Spice Hub", "12 MG Road", "Pune"), 1L);
    private final Order order = withId(new Order(customer, restaurant, "4 FC Road"), 42L);

    @Test
    void listReturnsOnlyTheCallersOrdersNewestFirstAsAPage() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(orderRepository.findByCustomerId(eq(5L), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(order), org.springframework.data.domain.PageRequest.of(1, 5), 6));

        PageResponse<OrderSummaryResponse> result = orderService.list(EMAIL, 1, 5);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(orderRepository).findByCustomerId(eq(5L), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(1);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(5);
        assertThat(pageable.getValue().getSort().toString()).isEqualTo("createdAt: DESC,id: DESC");
        assertThat(result.content()).singleElement().satisfies(row -> {
            assertThat(row.id()).isEqualTo(42L);
            assertThat(row.restaurantName()).isEqualTo("Spice Hub");
        });
        assertThat(result.totalElements()).isEqualTo(6);
    }

    @Test
    void getReturnsTheAssembledOrder() {
        OrderResponse assembled = org.mockito.Mockito.mock(OrderResponse.class);
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(orderRepository.findByIdAndCustomerId(42L, 5L)).thenReturn(Optional.of(order));
        when(orderAssembler.assemble(order)).thenReturn(assembled);

        assertThat(orderService.get(EMAIL, 42L)).isSameAs(assembled);
    }

    @Test
    void anotherCustomersOrderIsNotFound() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(orderRepository.findByIdAndCustomerId(77L, 5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.get(EMAIL, 77L)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> orderService.cancel(EMAIL, 77L, null)).isInstanceOf(ResourceNotFoundException.class);
        verify(orderStatusService, never()).apply(any(), any(), any(), any());
    }

    @Test
    void cancelAsksTheStateMachineToCancelAsTheCustomer() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(orderRepository.findByIdAndCustomerId(42L, 5L)).thenReturn(Optional.of(order));

        orderService.cancel(EMAIL, 42L, null);

        verify(orderStatusService).apply(order, OrderAction.CANCEL, customer, "Cancelled by customer");
    }

    @Test
    void cancelStoresTheTrimmedReason() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(orderRepository.findByIdAndCustomerId(42L, 5L)).thenReturn(Optional.of(order));

        orderService.cancel(EMAIL, 42L, "  changed my mind ");

        verify(orderStatusService).apply(order, OrderAction.CANCEL, customer, "changed my mind");
    }

    @Test
    void cancelTooLateIsRefusedByTheStateAndNothingIsAssembled() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(orderRepository.findByIdAndCustomerId(42L, 5L)).thenReturn(Optional.of(order));
        doThrow(new InvalidOrderTransitionException("Cannot cancel an order that is PREPARING."))
            .when(orderStatusService).apply(order, OrderAction.CANCEL, customer, "Cancelled by customer");

        assertThatThrownBy(() -> orderService.cancel(EMAIL, 42L, null))
            .isInstanceOf(InvalidOrderTransitionException.class);
        verify(orderAssembler, never()).assemble(any());
    }
}
