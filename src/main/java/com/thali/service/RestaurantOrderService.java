package com.thali.service;

import com.thali.dto.OrderResponse;
import com.thali.dto.OrderSummaryResponse;
import com.thali.dto.PageResponse;
import com.thali.exception.ResourceNotFoundException;
import com.thali.mapper.OrderMapper;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.User;
import com.thali.pattern.state.OrderAction;
import com.thali.repository.OrderRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The restaurant side of the lifecycle. Owners reach only orders of their own restaurants (anything else is
 * "not found"). Whether an action is allowed right now is decided by the order's state, not here.
 */
@Service
public class RestaurantOrderService {

    private final OrderRepository orderRepository;
    private final UserService userService;
    private final OrderStatusService orderStatusService;
    private final DeliveryAssignmentService deliveryAssignmentService;
    private final PaymentService paymentService;
    private final OrderAssembler orderAssembler;

    public RestaurantOrderService(OrderRepository orderRepository, UserService userService,
                                  OrderStatusService orderStatusService, DeliveryAssignmentService deliveryAssignmentService,
                                  PaymentService paymentService, OrderAssembler orderAssembler) {
        this.orderRepository = orderRepository;
        this.userService = userService;
        this.orderStatusService = orderStatusService;
        this.deliveryAssignmentService = deliveryAssignmentService;
        this.paymentService = paymentService;
        this.orderAssembler = orderAssembler;
    }

    /** Orders of all the owner's restaurants, newest first; {@code status} is an optional filter. */
    @Transactional(readOnly = true)
    public PageResponse<OrderSummaryResponse> list(String ownerEmail, OrderStatus status, int page, int size) {
        User owner = userService.requireUser(ownerEmail);
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id")));
        Page<Order> orders = status == null
            ? orderRepository.findByRestaurantOwnerId(owner.getId(), pageable)
            : orderRepository.findByRestaurantOwnerIdAndStatus(owner.getId(), status, pageable);
        return PageResponse.from(orders.map(OrderMapper::toSummary));
    }

    @Transactional(readOnly = true)
    public OrderResponse get(String ownerEmail, Long orderId) {
        return orderAssembler.assemble(findOwnOrder(ownerEmail, orderId));
    }

    /** An online-payment order can only be accepted once it is paid (cash on delivery needs no check). */
    @Transactional
    public OrderResponse accept(String ownerEmail, Long orderId) {
        User owner = userService.requireUser(ownerEmail);
        Order order = findOwnOrder(ownerEmail, orderId);
        if (order.getStatus() == OrderStatus.PLACED) {
            paymentService.requirePaidIfOnline(order); // unpaid online order: 409, nothing changes
        }                                              // any other status: the state machine gives its own 409 below
        orderStatusService.apply(order, OrderAction.ACCEPT, owner, "Accepted by restaurant");
        return orderAssembler.assemble(order);
    }

    @Transactional
    public OrderResponse reject(String ownerEmail, Long orderId, String reason) {
        return act(ownerEmail, orderId, OrderAction.REJECT, reason == null || reason.isBlank() ? "Rejected by restaurant" : reason.trim());
    }

    /**
     * The kitchen starts cooking. In the same transaction a delivery partner is offered the order, chosen by the
     * configured strategy. If nobody is on duty the order stays unassigned and {@link #assignPartner} can be used later.
     */
    @Transactional
    public OrderResponse startPreparing(String ownerEmail, Long orderId) {
        User owner = userService.requireUser(ownerEmail);
        Order order = findOwnOrder(ownerEmail, orderId);
        orderStatusService.apply(order, OrderAction.START_PREPARING, owner, "Kitchen started preparing");
        deliveryAssignmentService.autoAssign(order);
        return orderAssembler.assemble(order);
    }

    /** Offers the order to another partner (or to one for the first time). Not possible once a partner has accepted. */
    @Transactional
    public OrderResponse assignPartner(String ownerEmail, Long orderId) {
        Order order = findOwnOrder(ownerEmail, orderId);
        deliveryAssignmentService.reassign(order);
        return orderAssembler.assemble(order);
    }

    private OrderResponse act(String ownerEmail, Long orderId, OrderAction action, String note) {
        User owner = userService.requireUser(ownerEmail);
        Order order = findOwnOrder(ownerEmail, orderId);
        orderStatusService.apply(order, action, owner, note);
        return orderAssembler.assemble(order);
    }

    private Order findOwnOrder(String ownerEmail, Long orderId) {
        User owner = userService.requireUser(ownerEmail);
        return orderRepository.findByIdAndRestaurantOwnerId(orderId, owner.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
    }
}
