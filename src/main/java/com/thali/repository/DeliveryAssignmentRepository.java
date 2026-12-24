package com.thali.repository;

import com.thali.model.DeliveryAssignment;
import com.thali.model.DeliveryStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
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
}
