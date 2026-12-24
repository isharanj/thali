package com.thali.repository;

import com.thali.model.CouponRedemption;
import com.thali.model.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CouponRedemptionRepository extends JpaRepository<CouponRedemption, Long> {

    /** Uses of a coupon by everyone. Orders in {@code ignoredStatus} (CANCELLED) do not count: cancelling gives the use back. */
    @Query("select count(r) from CouponRedemption r where r.coupon.id = :couponId and r.order.status <> :ignoredStatus")
    long countUses(@Param("couponId") Long couponId, @Param("ignoredStatus") OrderStatus ignoredStatus);

    /** Uses of a coupon by one customer, again ignoring cancelled orders. */
    @Query("select count(r) from CouponRedemption r where r.coupon.id = :couponId and r.user.id = :userId and r.order.status <> :ignoredStatus")
    long countUsesByUser(@Param("couponId") Long couponId, @Param("userId") Long userId, @Param("ignoredStatus") OrderStatus ignoredStatus);
}
