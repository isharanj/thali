package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.exception.BusinessRuleException;
import com.thali.exception.InvalidOrderTransitionException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.pattern.state.OrderAction;
import com.thali.repository.OrderRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class RestaurantOrderServiceTest {

    private static final String OWNER_EMAIL = "owner@example.com";

    @Mock OrderRepository orderRepository;
    @Mock UserService userService;
    @Mock OrderStatusService orderStatusService;
    @Mock DeliveryAssignmentService deliveryAssignmentService;
    @Mock PaymentService paymentService;
    @Mock OrderAssembler orderAssembler;
    @InjectMocks RestaurantOrderService service;

    private final User owner = withId(new User(OWNER_EMAIL, "h", "Ravi", Role.RESTAURANT_OWNER), 7L);
    private final User customer = withId(new User("asha@example.com", "h", "Asha", Role.CUSTOMER), 5L);
    private Order order;

    @BeforeEach
    void setUp() {
        Restaurant restaurant = withId(new Restaurant(owner, "Spice Hub", "12 MG Road", "Pune"), 1L);
        order = withId(new Order(customer, restaurant, "4 FC Road"), 42L);
    }

    private void ownerOwnsTheOrder() {
        when(userService.requireUser(OWNER_EMAIL)).thenReturn(owner);
        when(orderRepository.findByIdAndRestaurantOwnerId(42L, 7L)).thenReturn(Optional.of(order));
    }

    // ---- lists ----

    @Test
    void listWithoutStatusUsesTheUnfilteredQuery() {
        when(userService.requireUser(OWNER_EMAIL)).thenReturn(owner);
        when(orderRepository.findByRestaurantOwnerId(eq(7L), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(order)));

        assertThat(service.list(OWNER_EMAIL, null, 0, 10).content()).hasSize(1);
        verify(orderRepository, never()).findByRestaurantOwnerIdAndStatus(any(), any(), any());
    }

    @Test
    void listWithStatusFiltersByIt() {
        when(userService.requireUser(OWNER_EMAIL)).thenReturn(owner);
        when(orderRepository.findByRestaurantOwnerIdAndStatus(eq(7L), eq(OrderStatus.PLACED), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(order)));

        assertThat(service.list(OWNER_EMAIL, OrderStatus.PLACED, 0, 10).content()).hasSize(1);
    }

    // ---- actions ----

    @Test
    void acceptAndRejectAskTheStateMachineWithTheRightAction() {
        ownerOwnsTheOrder();

        service.accept(OWNER_EMAIL, 42L);
        service.reject(OWNER_EMAIL, 42L, null);
        service.reject(OWNER_EMAIL, 42L, " out of stock ");

        verify(orderStatusService).apply(order, OrderAction.ACCEPT, owner, "Accepted by restaurant");
        verify(orderStatusService).apply(order, OrderAction.REJECT, owner, "Rejected by restaurant");
        verify(orderStatusService).apply(order, OrderAction.REJECT, owner, "out of stock");
        verify(deliveryAssignmentService, never()).autoAssign(any());
    }

    @Test
    void acceptChecksPaymentFirstForAPlacedOrder() {
        ownerOwnsTheOrder();

        service.accept(OWNER_EMAIL, 42L);

        InOrder inOrder = inOrder(paymentService, orderStatusService);
        inOrder.verify(paymentService).requirePaidIfOnline(order);
        inOrder.verify(orderStatusService).apply(order, OrderAction.ACCEPT, owner, "Accepted by restaurant");
    }

    @Test
    void anUnpaidOnlineOrderIsNotAcceptedAndNothingChanges() {
        ownerOwnsTheOrder();
        doThrow(new BusinessRuleException("Waiting for the customer's payment (PENDING), the order cannot be accepted yet"))
            .when(paymentService).requirePaidIfOnline(order);

        assertThatThrownBy(() -> service.accept(OWNER_EMAIL, 42L))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("Waiting for the customer's payment");
        verify(orderStatusService, never()).apply(any(), any(), any(), any());
    }

    @Test
    void forAnOrderNotInPlacedTheStateMachineAnswersAndPaymentIsNotConsulted() {
        order.setStatus(OrderStatus.DELIVERED);
        ownerOwnsTheOrder();
        doThrow(new InvalidOrderTransitionException("Cannot accept an order that is DELIVERED."))
            .when(orderStatusService).apply(order, OrderAction.ACCEPT, owner, "Accepted by restaurant");

        assertThatThrownBy(() -> service.accept(OWNER_EMAIL, 42L)).isInstanceOf(InvalidOrderTransitionException.class);
        verify(paymentService, never()).requirePaidIfOnline(any());
    }

    @Test
    void rejectDoesNotNeedPayment() {
        ownerOwnsTheOrder();

        service.reject(OWNER_EMAIL, 42L, null);

        verify(paymentService, never()).requirePaidIfOnline(any());
    }

    @Test
    void startPreparingMovesTheOrderAndThenOffersItToAPartnerInTheSameCall() {
        ownerOwnsTheOrder();

        service.startPreparing(OWNER_EMAIL, 42L);

        InOrder inOrder = inOrder(orderStatusService, deliveryAssignmentService);
        inOrder.verify(orderStatusService).apply(order, OrderAction.START_PREPARING, owner, "Kitchen started preparing");
        inOrder.verify(deliveryAssignmentService).autoAssign(order);
    }

    @Test
    void startPreparingInTheWrongStateOffersNothingToAnyPartner() {
        ownerOwnsTheOrder();
        doThrow(new InvalidOrderTransitionException("Cannot start preparing an order that is PLACED."))
            .when(orderStatusService).apply(order, OrderAction.START_PREPARING, owner, "Kitchen started preparing");

        assertThatThrownBy(() -> service.startPreparing(OWNER_EMAIL, 42L)).isInstanceOf(InvalidOrderTransitionException.class);
        verify(deliveryAssignmentService, never()).autoAssign(any());
    }

    @Test
    void assignPartnerRunsTheReassignmentForAnOwnOrder() {
        ownerOwnsTheOrder();

        service.assignPartner(OWNER_EMAIL, 42L);

        verify(deliveryAssignmentService).reassign(order);
    }

    @Test
    void assignPartnerPassesThroughTheRefusalWhenAPartnerAlreadyAccepted() {
        ownerOwnsTheOrder();
        doThrow(new BusinessRuleException("The delivery partner already accepted this order, so it cannot be reassigned"))
            .when(deliveryAssignmentService).reassign(order);

        assertThatThrownBy(() -> service.assignPartner(OWNER_EMAIL, 42L))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("already accepted");
    }

    @Test
    void anotherRestaurantsOrderIsNotFoundForEveryAction() {
        when(userService.requireUser(OWNER_EMAIL)).thenReturn(owner);
        when(orderRepository.findByIdAndRestaurantOwnerId(42L, 7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(OWNER_EMAIL, 42L)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.accept(OWNER_EMAIL, 42L)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.reject(OWNER_EMAIL, 42L, null)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.startPreparing(OWNER_EMAIL, 42L)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.assignPartner(OWNER_EMAIL, 42L)).isInstanceOf(ResourceNotFoundException.class);
        verify(orderStatusService, never()).apply(any(), any(), any(), any());
        verify(deliveryAssignmentService, never()).autoAssign(any());
        verify(deliveryAssignmentService, never()).reassign(any());
    }

    @Test
    void forbiddenTransitionIsPassedThroughAndNothingIsAssembled() {
        ownerOwnsTheOrder();
        doThrow(new InvalidOrderTransitionException("Cannot accept an order that is DELIVERED."))
            .when(orderStatusService).apply(order, OrderAction.ACCEPT, owner, "Accepted by restaurant");

        assertThatThrownBy(() -> service.accept(OWNER_EMAIL, 42L)).isInstanceOf(InvalidOrderTransitionException.class);
        verify(orderAssembler, never()).assemble(any());
    }
}
