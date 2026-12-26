package com.thali.service;

import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.DeliveryAssignmentRepository;
import com.thali.repository.OrderRepository;
import com.thali.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Decides who may watch an order live. It mirrors the REST rules: a customer sees their own orders, a restaurant owner
 * the orders of their restaurants, a delivery partner the orders assigned to them. Everyone else, including admins
 * (who have no order access in the REST API either), is refused.
 */
@Service
public class OrderTopicAccessService {

    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final DeliveryAssignmentRepository deliveryAssignmentRepository;

    public OrderTopicAccessService(UserRepository userRepository, OrderRepository orderRepository,
                                   DeliveryAssignmentRepository deliveryAssignmentRepository) {
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
        this.deliveryAssignmentRepository = deliveryAssignmentRepository;
    }

    @Transactional(readOnly = true)
    public boolean canWatch(String email, long orderId) {
        return userRepository.findByEmail(email)
            .filter(User::isActive)
            .map(user -> switch (user.getRole()) {
                case CUSTOMER -> orderRepository.existsByIdAndCustomerId(orderId, user.getId());
                case RESTAURANT_OWNER -> orderRepository.existsByIdAndRestaurantOwnerId(orderId, user.getId());
                case DELIVERY_PARTNER -> deliveryAssignmentRepository.findByOrderIdAndPartnerId(orderId, user.getId()).isPresent();
                case ADMIN -> false;
            })
            .orElse(false);
    }

    /** The rider's live position is more private than the order's status: only the customer waiting for the food may follow it. */
    @Transactional(readOnly = true)
    public boolean canFollowRider(String email, long orderId) {
        return userRepository.findByEmail(email)
            .filter(user -> user.isActive() && user.getRole() == Role.CUSTOMER)
            .map(user -> orderRepository.existsByIdAndCustomerId(orderId, user.getId()))
            .orElse(false);
    }
}
