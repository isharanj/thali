package com.thali.service;

import com.thali.exception.BusinessRuleException;
import com.thali.model.DeliveryAssignment;
import com.thali.model.DeliveryPartnerProfile;
import com.thali.model.DeliveryStatus;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.Restaurant;
import com.thali.model.User;
import com.thali.pattern.observer.DeliveryAssignedEvent;
import com.thali.pattern.strategy.assignment.GeoPoint;
import com.thali.pattern.strategy.assignment.PartnerAssignmentStrategyFactory;
import com.thali.pattern.strategy.assignment.PartnerCandidate;
import com.thali.repository.DeliveryAssignmentRepository;
import com.thali.repository.DeliveryAssignmentRepository.PartnerLoad;
import com.thali.repository.DeliveryPartnerProfileRepository;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Offers an order to a delivery partner. This class gathers the facts (who is on duty, where they are, how busy they
 * are) and saves the result; WHICH partner is chosen is up to the configured strategy (NEAREST or LEAST_BUSY).
 */
@Service
public class DeliveryAssignmentService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryAssignmentService.class);
    /** Deliveries that still occupy a partner. */
    private static final Set<DeliveryStatus> ACTIVE = EnumSet.of(DeliveryStatus.ASSIGNED, DeliveryStatus.ACCEPTED, DeliveryStatus.PICKED_UP);

    private final DeliveryAssignmentRepository assignmentRepository;
    private final DeliveryPartnerProfileRepository profileRepository;
    private final PartnerAssignmentStrategyFactory strategyFactory;
    private final ApplicationEventPublisher eventPublisher;

    public DeliveryAssignmentService(DeliveryAssignmentRepository assignmentRepository,
                                     DeliveryPartnerProfileRepository profileRepository,
                                     PartnerAssignmentStrategyFactory strategyFactory,
                                     ApplicationEventPublisher eventPublisher) {
        this.assignmentRepository = assignmentRepository;
        this.profileRepository = profileRepository;
        this.strategyFactory = strategyFactory;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Called when the kitchen starts preparing. Offers the order to the best partner. If nobody is on duty the order
     * simply stays unassigned (logged), and the restaurant can try again later with {@link #reassign}.
     */
    @Transactional
    public Optional<DeliveryAssignment> autoAssign(Order order) {
        Optional<DeliveryAssignment> existing = assignmentRepository.findByOrderId(order.getId());
        if (existing.isPresent()) {
            return existing;
        }
        Optional<User> chosen = choosePartner(order, Set.of());
        if (chosen.isEmpty()) {
            log.info("No delivery partner available for order #{}", order.getId());
            return Optional.empty();
        }
        DeliveryAssignment assignment = assignmentRepository.save(new DeliveryAssignment(order, chosen.get()));
        publish(order, chosen.get());
        return Optional.of(assignment);
    }

    /**
     * Offers the order again, to somebody other than the current partner. Allowed while the order is PREPARING and
     * no partner has accepted yet (a partner who accepted is committed).
     */
    @Transactional
    public DeliveryAssignment reassign(Order order) {
        if (order.getStatus() != OrderStatus.PREPARING) {
            throw new BusinessRuleException("A delivery partner can only be (re)assigned while the order is PREPARING, not " + order.getStatus());
        }
        Optional<DeliveryAssignment> existing = assignmentRepository.findByOrderId(order.getId());
        if (existing.isPresent() && existing.get().getStatus() != DeliveryStatus.ASSIGNED) {
            throw new BusinessRuleException("The delivery partner already accepted this order, so it cannot be reassigned");
        }
        Set<Long> skip = existing.map(found -> Set.of(found.getPartner().getId())).orElse(Set.of());
        User chosen = choosePartner(order, skip)
            .orElseThrow(() -> new BusinessRuleException("No delivery partner is available right now"));

        DeliveryAssignment assignment = existing.orElseGet(() -> new DeliveryAssignment(order, chosen));
        assignment.setPartner(chosen);
        assignment.setStatus(DeliveryStatus.ASSIGNED);
        assignmentRepository.save(assignment);
        publish(order, chosen);
        return assignment;
    }

    private Optional<User> choosePartner(Order order, Set<Long> excludedPartnerIds) {
        List<DeliveryPartnerProfile> onDuty = profileRepository.findAvailablePartners().stream()
            .filter(profile -> !excludedPartnerIds.contains(profile.getUser().getId()))
            .toList();
        if (onDuty.isEmpty()) {
            return Optional.empty();
        }

        Map<Long, Long> load = assignmentRepository
            .countActiveByPartner(onDuty.stream().map(profile -> profile.getUser().getId()).toList(), ACTIVE).stream()
            .collect(Collectors.toMap(PartnerLoad::getPartnerId, PartnerLoad::getActiveCount));
        List<PartnerCandidate> candidates = onDuty.stream()
            .map(profile -> new PartnerCandidate(profile.getUser(), locationOf(profile.getLatitude(), profile.getLongitude()),
                load.getOrDefault(profile.getUser().getId(), 0L)))
            .toList();

        Restaurant restaurant = order.getRestaurant();
        return strategyFactory.current()
            .choose(locationOf(restaurant.getLatitude(), restaurant.getLongitude()), candidates)
            .map(PartnerCandidate::partner);
    }

    private static GeoPoint locationOf(BigDecimal latitude, BigDecimal longitude) {
        return latitude == null || longitude == null ? null : new GeoPoint(latitude.doubleValue(), longitude.doubleValue());
    }

    private void publish(Order order, User partner) {
        eventPublisher.publishEvent(new DeliveryAssignedEvent(order.getId(), partner.getEmail(), order.getRestaurant().getName()));
    }
}
