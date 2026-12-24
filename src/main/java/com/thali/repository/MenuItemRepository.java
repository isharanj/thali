package com.thali.repository;

import com.thali.model.MenuItem;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MenuItemRepository extends JpaRepository<MenuItem, Long> {

    /** Finds an item only if it belongs to the given restaurant (via its category). */
    Optional<MenuItem> findByIdAndCategoryRestaurantId(Long id, Long restaurantId);

    /**
     * All items of a restaurant in one query. "join fetch" loads each item's category together with it,
     * so building the menu does not fire one extra query per item.
     */
    @Query("""
        select i from MenuItem i join fetch i.category c
        where c.restaurant.id = :restaurantId and (:onlyAvailable = false or i.available = true)
        order by i.name
        """)
    List<MenuItem> findMenuItems(@Param("restaurantId") Long restaurantId, @Param("onlyAvailable") boolean onlyAvailable);
}
