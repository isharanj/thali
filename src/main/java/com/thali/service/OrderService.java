package com.thali.service;

import com.thali.dto.OrderResponse;
import com.thali.dto.OrderSummaryResponse;
import com.thali.dto.PageResponse;
import com.thali.exception.ResourceNotFoundException;
import com.thali.mapper.OrderMapper;
import com.thali.model.Order;
import com.thali.model.User;
import com.thali.pattern.state.OrderAction;
import com.thali.repository.OrderRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The customer's view of their own orders. Another customer's order is "not found". */
@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final UserService userService;
    private final OrderStatusService orderStatusService;
    private final OrderAssembler orderAssembler;

    public OrderService(OrderRepository orderRepository, UserService userService,
                        OrderStatusService orderStatusService, OrderAssembler orderAssembler) {
        this.orderRepository = orderRepository;
        this.userService = userService;
        this.orderStatusService = orderStatusService;
        this.orderAssembler = orderAssembler;
    }

    /** Newest first. {@code page} starts at 0. */
    @Transactional(readOnly = true)
    public PageResponse<OrderSummaryResponse> list(String customerEmail, int page, int size) {
        User customer = userService.requireUser(customerEmail);
        Sort newestFirst = Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id"));
        return PageResponse.from(orderRepository.findByCustomerId(customer.getId(), PageRequest.of(page, size, newestFirst))
            .map(OrderMapper::toSummary));
    }

    @Transactional(readOnly = true)
    public OrderResponse get(String customerEmail, Long orderId) {
        return orderAssembler.assemble(findOwnOrder(customerEmail, orderId));
    }

    /** Allowed by the order's state: only while PLACED or ACCEPTED. Later it is a 409 explaining why. */
    @Transactional
    public OrderResponse cancel(String customerEmail, Long orderId, String reason) {
        User customer = userService.requireUser(customerEmail);
        Order order = findOwnOrder(customerEmail, orderId);
        orderStatusService.apply(order, OrderAction.CANCEL, customer, reason == null || reason.isBlank() ? "Cancelled by customer" : reason.trim());
        return orderAssembler.assemble(order);
    }

    private Order findOwnOrder(String customerEmail, Long orderId) {
        User customer = userService.requireUser(customerEmail);
        return orderRepository.findByIdAndCustomerId(orderId, customer.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
    }
}
