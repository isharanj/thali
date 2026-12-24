package com.thali.service;

import com.thali.dto.OrderResponse;
import com.thali.mapper.OrderMapper;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.repository.DeliveryAssignmentRepository;
import com.thali.repository.PaymentRepository;
import com.thali.repository.OrderStatusHistoryRepository;
import com.thali.repository.ReviewRepository;
import org.springframework.stereotype.Component;

/** Builds the full order response (lines, bill, delivery progress, status timeline, review), shared by the customer and restaurant services. */
@Component
public class OrderAssembler {

    private final OrderStatusHistoryRepository historyRepository;
    private final DeliveryAssignmentRepository assignmentRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;
    private final ReviewRepository reviewRepository;

    public OrderAssembler(OrderStatusHistoryRepository historyRepository, DeliveryAssignmentRepository assignmentRepository,
                          PaymentRepository paymentRepository, PaymentService paymentService, ReviewRepository reviewRepository) {
        this.historyRepository = historyRepository;
        this.assignmentRepository = assignmentRepository;
        this.paymentRepository = paymentRepository;
        this.paymentService = paymentService;
        this.reviewRepository = reviewRepository;
    }

    public OrderResponse assemble(Order order) {
        return OrderMapper.toResponse(order,
            historyRepository.findByOrderIdOrderByCreatedAtAscIdAsc(order.getId()),
            assignmentRepository.findByOrderId(order.getId()).orElse(null),
            paymentRepository.findByOrderId(order.getId()).map(paymentService::toInfo).orElse(null),
            order.getStatus() == OrderStatus.DELIVERED ? reviewRepository.findByOrderId(order.getId()).orElse(null) : null);
    }
}
