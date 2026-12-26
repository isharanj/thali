package com.thali.service;

import com.thali.dto.DeliveryAssignmentResponse;
import com.thali.dto.DeliveryProfileRequest;
import com.thali.dto.DeliveryProfileResponse;
import com.thali.dto.OrderResponse;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.mapper.DeliveryMapper;
import com.thali.model.DeliveryAssignment;
import com.thali.model.DeliveryPartnerProfile;
import com.thali.model.DeliveryStatus;
import com.thali.model.Order;
import com.thali.model.User;
import com.thali.pattern.state.OrderAction;
import com.thali.repository.DeliveryAssignmentRepository;
import com.thali.repository.DeliveryPartnerProfileRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The delivery partner's side: see own deliveries, accept one, pick it up at the restaurant, hand it over.
 * A partner can only reach orders assigned to them (anything else is "not found").
 * Picking up and delivering also move the ORDER along, through the order state machine.
 */
@Service
public class DeliveryService {

    private final DeliveryAssignmentRepository deliveryAssignmentRepository;
    private final DeliveryPartnerProfileRepository profileRepository;
    private final UserService userService;
    private final OrderStatusService orderStatusService;
    private final OrderAssembler orderAssembler;
    private final PaymentService paymentService;
    private final Clock clock;

    public DeliveryService(DeliveryAssignmentRepository deliveryAssignmentRepository,
                           DeliveryPartnerProfileRepository profileRepository, UserService userService,
                           OrderStatusService orderStatusService, OrderAssembler orderAssembler,
                           PaymentService paymentService, Clock clock) {
        this.deliveryAssignmentRepository = deliveryAssignmentRepository;
        this.profileRepository = profileRepository;
        this.userService = userService;
        this.orderStatusService = orderStatusService;
        this.orderAssembler = orderAssembler;
        this.paymentService = paymentService;
        this.clock = clock;
    }

    /** A delivery partner sees only their own assignments: the query is filtered by the caller's id, never by a request parameter. */
    @Transactional(readOnly = true)
    public List<DeliveryAssignmentResponse> listOwnAssignments(String partnerEmail) {
        User partner = userService.requireUser(partnerEmail);
        return deliveryAssignmentRepository.findByPartnerIdOrderByCreatedAtDesc(partner.getId()).stream()
            .map(DeliveryMapper::toResponse)
            .toList();
    }

    /** Step 1: the partner agrees to take the delivery. Only possible while it is merely offered (ASSIGNED). */
    @Transactional
    public OrderResponse accept(String partnerEmail, Long orderId) {
        DeliveryAssignment assignment = findOwnAssignment(partnerEmail, orderId);
        if (assignment.getStatus() != DeliveryStatus.ASSIGNED) {
            throw new BusinessRuleException("This delivery is already " + assignment.getStatus() + ", it cannot be accepted");
        }
        assignment.setStatus(DeliveryStatus.ACCEPTED);
        assignment.setAcceptedAt(LocalDateTime.now(clock));
        return orderAssembler.assemble(assignment.getOrder());
    }

    /** Step 2: the partner collects the food. Needs step 1 first; moves the order to OUT_FOR_DELIVERY. */
    @Transactional
    public OrderResponse pickUp(String partnerEmail, Long orderId) {
        User partner = userService.requireUser(partnerEmail);
        DeliveryAssignment assignment = findOwnAssignment(partnerEmail, orderId);
        if (assignment.getStatus() == DeliveryStatus.ASSIGNED) {
            throw new BusinessRuleException("Accept the delivery before picking it up");
        }
        if (assignment.getStatus() != DeliveryStatus.ACCEPTED) {
            throw new BusinessRuleException("This delivery is already " + assignment.getStatus() + ", it cannot be picked up");
        }
        Order order = assignment.getOrder();
        // The order's own state decides if the food is ready to leave (it must be PREPARING).
        orderStatusService.apply(order, OrderAction.PICK_UP, partner, "Picked up by " + partner.getFullName());

        assignment.setStatus(DeliveryStatus.PICKED_UP);
        assignment.setPickedUpAt(LocalDateTime.now(clock));
        return orderAssembler.assemble(order);
    }

    /** Step 3: the partner hands the food to the customer. */
    @Transactional
    public OrderResponse markDelivered(String partnerEmail, Long orderId) {
        User partner = userService.requireUser(partnerEmail);
        DeliveryAssignment assignment = findOwnAssignment(partnerEmail, orderId);
        Order order = assignment.getOrder();

        orderStatusService.apply(order, OrderAction.DELIVER, partner, "Delivered by " + partner.getFullName());
        paymentService.onDelivered(order); // cash on delivery: the partner has collected the money

        assignment.setStatus(DeliveryStatus.DELIVERED);
        assignment.setDeliveredAt(LocalDateTime.now(clock));
        assignment.forgetRiderPosition();
        return orderAssembler.assemble(order);
    }

    @Transactional(readOnly = true)
    public DeliveryProfileResponse getProfile(String partnerEmail) {
        User partner = userService.requireUser(partnerEmail);
        return profileRepository.findByUserId(partner.getId())
            .map(DeliveryService::toResponse)
            .orElseGet(() -> new DeliveryProfileResponse(null, null, false, null));
    }

    /** Where the partner is and whether they are on duty. Only on-duty partners are offered deliveries. */
    @Transactional
    public DeliveryProfileResponse updateProfile(String partnerEmail, DeliveryProfileRequest request) {
        User partner = userService.requireUser(partnerEmail);
        DeliveryPartnerProfile profile = profileRepository.findByUserId(partner.getId())
            .orElseGet(() -> new DeliveryPartnerProfile(partner));
        profile.update(request.latitude(), request.longitude(), request.available(), LocalDateTime.now(clock));
        return toResponse(profileRepository.save(profile));
    }

    private DeliveryAssignment findOwnAssignment(String partnerEmail, Long orderId) {
        User partner = userService.requireUser(partnerEmail);
        return deliveryAssignmentRepository.findByOrderIdAndPartnerId(orderId, partner.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Delivery not found"));
    }

    private static DeliveryProfileResponse toResponse(DeliveryPartnerProfile profile) {
        return new DeliveryProfileResponse(profile.getLatitude(), profile.getLongitude(), profile.isAvailable(), profile.getLocationUpdatedAt());
    }
}
