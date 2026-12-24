package com.thali.repository;

import com.thali.model.DeliveryPartnerProfile;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DeliveryPartnerProfileRepository extends JpaRepository<DeliveryPartnerProfile, Long> {

    Optional<DeliveryPartnerProfile> findByUserId(Long userId);

    /** Everyone who may be offered a delivery: on duty, account active, really a delivery partner. One query, user loaded with it. */
    @Query("""
        select p from DeliveryPartnerProfile p join fetch p.user u
        where p.available = true and u.active = true and u.role = com.thali.model.Role.DELIVERY_PARTNER
        """)
    List<DeliveryPartnerProfile> findAvailablePartners();
}
