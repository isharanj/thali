package com.thali.service;

import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.OrderStatusHistory;
import com.thali.model.User;
import com.thali.pattern.observer.OrderStatusChangedEvent;
import com.thali.pattern.state.OrderAction;
import com.thali.pattern.state.OrderStateFactory;
import com.thali.repository.OrderStatusHistoryRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one place where an order's status changes. It asks the current state object whether the action is allowed
 * (State pattern), then in the SAME transaction: updates the order, writes the order_status_history row, and
 * publishes the event the observers listen to (Observer pattern). Callers must already be inside a transaction.
 */
@Service
public class OrderStatusService {

    private final OrderStateFactory stateFactory;
    private final OrderStatusHistoryRepository historyRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final PaymentService paymentService;

    public OrderStatusService(OrderStateFactory stateFactory, OrderStatusHistoryRepository historyRepository,
                              ApplicationEventPublisher eventPublisher, PaymentService paymentService) {
        this.stateFactory = stateFactory;
        this.historyRepository = historyRepository;
        this.eventPublisher = eventPublisher;
        this.paymentService = paymentService;
    }

    /** First history row of a new order: no previous status. */
    @Transactional
    public void recordPlaced(Order order, User customer) {
        historyRepository.save(new OrderStatusHistory(order, null, OrderStatus.PLACED, customer, "Order placed"));
        eventPublisher.publishEvent(eventFor(order, null, OrderStatus.PLACED, customer));
    }

    /**
     * @throws com.thali.exception.InvalidOrderTransitionException (409) if the order's state does not offer the action
     * @throws com.thali.exception.ActionNotPermittedException     (403) if the actor's role may not perform it
     */
    @Transactional
    public void apply(Order order, OrderAction action, User actor, String note) {
        OrderStatus from = order.getStatus();
        OrderStatus to = stateFactory.stateFor(from).handle(action, actor.getRole()); // throws if not allowed: nothing below runs
        if (to == OrderStatus.CANCELLED) {
            // Money first, before anything changes: a paid order is refunded, an unpaid one has its payment cancelled.
            // If Razorpay refuses the refund this throws and the order is left exactly as it was (still cancellable, nothing half-done).
            paymentService.settleCancelledOrder(order);
        }
        order.setStatus(to);
        historyRepository.save(new OrderStatusHistory(order, from, to, actor, note));
        eventPublisher.publishEvent(eventFor(order, from, to, actor));
    }

    private OrderStatusChangedEvent eventFor(Order order, OrderStatus from, OrderStatus to, User actor) {
        return new OrderStatusChangedEvent(
            order.getId(), from, to, actor.getRole(),
            order.getRestaurant().getName(),
            order.getCustomer().getEmail(),
            order.getRestaurant().getOwner().getEmail());
    }
}
