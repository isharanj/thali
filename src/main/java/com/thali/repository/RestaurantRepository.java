package com.thali.repository;

import com.thali.dto.RestaurantLocation;
import com.thali.model.ApprovalStatus;
import com.thali.model.Restaurant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** {@link JpaSpecificationExecutor} adds findAll(Specification, Pageable), used by the customer search. */
public interface RestaurantRepository extends JpaRepository<Restaurant, Long>, JpaSpecificationExecutor<Restaurant> {

    List<Restaurant> findByOwnerIdOrderByCreatedAtDesc(Long ownerId);

    /** Only the ids: the admin report needs them as a filter, not the whole rows. */
    @Query("select r.id from Restaurant r")
    List<Long> findAllIds();

    /** Ownership check built into the query: someone else's restaurant simply is not found. */
    Optional<Restaurant> findByIdAndOwnerId(Long id, Long ownerId);

    List<Restaurant> findByApprovalStatusOrderByCreatedAtAsc(ApprovalStatus approvalStatus);

    /** Every restaurant customers can see that has a map position; only the three columns that are needed. */
    @Query("""
        select new com.thali.dto.RestaurantLocation(r.city, r.latitude, r.longitude) from Restaurant r
        where r.approvalStatus = com.thali.model.ApprovalStatus.APPROVED and r.active = true
          and r.latitude is not null and r.longitude is not null
        """)
    List<RestaurantLocation> findPublicLocations();

    /**
     * Adds one review to the restaurant's totals. The database does the "+ 1" itself, so two reviews at the same moment both count
     * (reading the number in Java and writing it back could lose one). MySQL recalculates rating_average on its own.
     */
    @Modifying
    @Query(value = "UPDATE restaurants SET rating_count = rating_count + 1, rating_total = rating_total + :rating WHERE id = :restaurantId",
        nativeQuery = true)
    void addRating(@Param("restaurantId") Long restaurantId, @Param("rating") int rating);
}
