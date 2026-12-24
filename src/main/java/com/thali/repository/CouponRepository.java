package com.thali.repository;

import com.thali.model.Coupon;
import com.thali.model.OrderStatus;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CouponRepository extends JpaRepository<Coupon, Long> {

    Optional<Coupon> findByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCase(String code);

    /** Public coupons that are switched on, inside their dates and not used up. Like everywhere else, cancelled orders do not count as uses. */
    @Query("""
        select c from Coupon c
        where c.publicOffer = true and c.active = true and c.validFrom <= :now and c.validUntil >= :now
          and (c.usageLimit is null
               or c.usageLimit > (select count(r) from CouponRedemption r where r.coupon = c and r.order.status <> :ignoredStatus))
        order by c.minOrderAmount, c.id
        """)
    List<Coupon> findPublicOffers(@Param("now") LocalDateTime now, @Param("ignoredStatus") OrderStatus ignoredStatus);

    /**
     * Used by checkout: locks the coupon row until the transaction ends, so two customers checking out at the same
     * moment cannot both take the last use of a limited coupon.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Coupon c where upper(c.code) = upper(:code)")
    Optional<Coupon> lockByCode(@Param("code") String code);
}
