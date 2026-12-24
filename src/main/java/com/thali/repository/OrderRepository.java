package com.thali.repository;

import com.thali.model.Order;
import com.thali.model.OrderStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<Order, Long> {

    List<Order> findByCustomerIdOrderByCreatedAtDesc(Long customerId);

    List<Order> findByRestaurantIdAndStatusOrderByCreatedAtDesc(Long restaurantId, OrderStatus status);

    // The entity graph loads restaurant and customer together with the page of orders, so a list does not fire 2 extra queries per row.

    @EntityGraph(attributePaths = {"restaurant", "customer"})
    Page<Order> findByCustomerId(Long customerId, Pageable pageable);

    /** Ownership built into the query: someone else's order is simply not found. */
    Optional<Order> findByIdAndCustomerId(Long id, Long customerId);

    boolean existsByIdAndCustomerId(Long id, Long customerId);

    boolean existsByIdAndRestaurantOwnerId(Long id, Long ownerId);

    @EntityGraph(attributePaths = {"restaurant", "customer"})
    Page<Order> findByRestaurantOwnerId(Long ownerId, Pageable pageable);

    @EntityGraph(attributePaths = {"restaurant", "customer"})
    Page<Order> findByRestaurantOwnerIdAndStatus(Long ownerId, OrderStatus status, Pageable pageable);

    Optional<Order> findByIdAndRestaurantOwnerId(Long id, Long ownerId);
}
