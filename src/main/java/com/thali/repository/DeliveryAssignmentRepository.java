package com.thali.repository;

import com.thali.model.DeliveryAssignment;
import com.thali.model.DeliveryStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryAssignmentRepository extends JpaRepository<DeliveryAssignment, Long> {

    /** How many unfinished deliveries a partner has. */
    interface PartnerLoad {
        Long getPartnerId();

        long getActiveCount();
    }

    Optional<DeliveryAssignment> findByOrderId(Long orderId);

    /** A partner can only reach an order that is assigned to them. */
    Optional<DeliveryAssignment> findByOrderIdAndPartnerId(Long orderId, Long partnerId);

    List<DeliveryAssignment> findByPartnerIdAndStatus(Long partnerId, DeliveryStatus status);

    List<DeliveryAssignment> findByPartnerIdOrderByCreatedAtDesc(Long partnerId);

    /**
     * Unfinished-delivery counts for many partners in ONE grouped query (not one query per partner).
     * Served by idx_delivery_assignments_partner_status (partner_id, status).
     */
    @Query("""
        select a.partner.id as partnerId, count(a) as activeCount
        from DeliveryAssignment a
        where a.partner.id in :partnerIds and a.status in :activeStatuses
        group by a.partner.id
        """)
    List<PartnerLoad> countActiveByPartner(@Param("partnerIds") Collection<Long> partnerIds,
                                           @Param("activeStatuses") Collection<DeliveryStatus> activeStatuses);

    /**
     * Saves the rider's position, but only while the order is on its way. One UPDATE that checks the status itself: loading the
     * row and saving it back could overwrite a "delivered" that happens at the same moment.
     *
     * @return 1 if the position was saved, 0 if the order is not on its way
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        update DeliveryAssignment a
        set a.riderLatitude = :latitude, a.riderLongitude = :longitude, a.riderLocatedAt = :at
        where a.id = :id and a.status = com.thali.model.DeliveryStatus.PICKED_UP
        """)
    int moveRider(@Param("id") Long id, @Param("latitude") BigDecimal latitude, @Param("longitude") BigDecimal longitude,
                  @Param("at") LocalDateTime at);

    /** The rides a partner started after the given moment, with everything needed to draw them (one query). */
    @Query("""
        select a from DeliveryAssignment a
        join fetch a.order o join fetch o.restaurant left join fetch o.deliveryAddress
        where a.partner.email = :partnerEmail and a.status = com.thali.model.DeliveryStatus.PICKED_UP and a.pickedUpAt >= :since
        """)
    List<DeliveryAssignment> findRidesStartedSince(@Param("partnerEmail") String partnerEmail, @Param("since") LocalDateTime since);
}
