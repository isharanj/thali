package com.thali.service;

import com.thali.dto.RiderPositionRequest;
import com.thali.dto.TrackingResponse;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.mapper.TrackingMapper;
import com.thali.model.DeliveryAssignment;
import com.thali.model.DeliveryStatus;
import com.thali.model.Order;
import com.thali.model.User;
import com.thali.pattern.observer.RiderMovedEvent;
import com.thali.repository.DeliveryAssignmentRepository;
import com.thali.repository.OrderRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Live tracking: the rider reports where they are, the customer sees it on a map.
 * Privacy: a position is accepted and shown only between pick-up and hand-over, and only to the customer of that order.
 */
@Service
public class RiderTrackingService {

    private final DeliveryAssignmentRepository assignmentRepository;
    private final OrderRepository orderRepository;
    private final UserService userService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public RiderTrackingService(DeliveryAssignmentRepository assignmentRepository, OrderRepository orderRepository,
                                UserService userService, ApplicationEventPublisher eventPublisher, Clock clock) {
        this.assignmentRepository = assignmentRepository;
        this.orderRepository = orderRepository;
        this.userService = userService;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    /** Saves the rider's position and announces it. Refused (409) unless this order is on its way. */
    @Transactional
    public void reportPosition(String partnerEmail, Long orderId, RiderPositionRequest position) {
        User partner = userService.requireUser(partnerEmail);
        DeliveryAssignment assignment = assignmentRepository.findByOrderIdAndPartnerId(orderId, partner.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Delivery not found"));

        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        if (assignmentRepository.moveRider(assignment.getId(), position.latitude(), position.longitude(), now) == 0) {
            throw new BusinessRuleException("A position can only be shared while the order is on its way");
        }
        eventPublisher.publishEvent(new RiderMovedEvent(orderId, position.latitude(), position.longitude(), now));
    }

    /** Everything the customer's map needs when the page opens; after that the moves arrive over the WebSocket. */
    @Transactional(readOnly = true)
    public TrackingResponse track(String customerEmail, Long orderId) {
        User customer = userService.requireUser(customerEmail);
        Order order = orderRepository.findByIdAndCustomerId(orderId, customer.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        DeliveryAssignment ride = assignmentRepository.findByOrderId(orderId)
            .filter(assignment -> assignment.getStatus() == DeliveryStatus.PICKED_UP)
            .orElse(null);
        return TrackingMapper.toResponse(order, ride);
    }
}
