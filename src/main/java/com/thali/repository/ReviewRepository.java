package com.thali.repository;

import com.thali.model.Review;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    /** Loads the customers together with the page of reviews, because each review shows who wrote it. */
    @EntityGraph(attributePaths = "customer")
    Page<Review> findByRestaurantId(Long restaurantId, Pageable pageable);

    @EntityGraph(attributePaths = "customer")
    Optional<Review> findByOrderId(Long orderId);

    boolean existsByOrderId(Long orderId);
}
