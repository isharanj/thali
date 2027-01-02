package com.thali.repository;

import com.thali.model.MenuItem;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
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

    /**
     * Available dishes of restaurants customers may see, open and best rated ones first. A null filter is skipped. locate() finds text
     * anywhere in a column without % and _ acting as wildcards; like "=", it ignores case because of the database's collation.
     */
    @Query("""
        select i from MenuItem i join fetch i.category c join fetch c.restaurant r
        where i.available = true and r.active = true and r.approvalStatus = com.thali.model.ApprovalStatus.APPROVED
          and (:text is null or locate(:text, i.name) > 0 or locate(:text, i.description) > 0)
          and (:cuisine is null or r.cuisine = :cuisine)
          and (:city is null or r.city = :city)
          and (:vegetarianOnly = false or i.vegetarian = true)
          and (:maxPrice is null or i.price <= :maxPrice)
        order by r.open desc, r.ratingAverage desc, i.price, i.id
        """)
    List<MenuItem> searchDishes(@Param("text") String text, @Param("cuisine") String cuisine, @Param("city") String city,
                                @Param("vegetarianOnly") boolean vegetarianOnly, @Param("maxPrice") BigDecimal maxPrice, Limit limit);
}
