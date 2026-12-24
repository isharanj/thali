package com.thali.repository;

import com.thali.model.Cart;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CartRepository extends JpaRepository<Cart, Long> {

    /** The entity graph loads the cart, its restaurant, its lines and their dishes in one query (no N+1). */
    @EntityGraph(attributePaths = {"restaurant", "items", "items.menuItem"})
    Optional<Cart> findByUserId(Long userId);

    /**
     * Used by checkout: locks the cart row until the transaction ends (SELECT ... FOR UPDATE).
     * If the customer double-clicks "Place order", the second request waits, then finds an empty cart
     * instead of creating a second order from the same items.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Cart c where c.user.id = :userId")
    Optional<Cart> lockByUserId(@Param("userId") Long userId);
}
