package com.thali.service;

import com.thali.exception.InvalidCouponException;
import com.thali.model.Coupon;
import com.thali.model.CouponRedemption;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.User;
import com.thali.repository.CouponRedemptionRepository;
import com.thali.repository.CouponRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Decides whether a coupon may be used right now, and records its use. The rules, in the order they are checked:
 * the code exists; it is switched on; it has started; it has not expired; the food total reaches the minimum order;
 * the overall usage limit is not used up; this customer's own limit is not used up.
 * What a valid coupon is worth is calculated elsewhere, by the discount strategies.
 */
@Service
public class CouponService {

    private final CouponRepository couponRepository;
    private final CouponRedemptionRepository redemptionRepository;
    private final Clock clock;

    public CouponService(CouponRepository couponRepository, CouponRedemptionRepository redemptionRepository, Clock clock) {
        this.couponRepository = couponRepository;
        this.redemptionRepository = redemptionRepository;
        this.clock = clock;
    }

    /** For quotes: checks the coupon without reserving anything. */
    @Transactional(readOnly = true)
    public Coupon validateForQuote(String code, User customer, BigDecimal subtotal) {
        Optional<Coupon> coupon = couponRepository.findByCodeIgnoreCase(code.trim());
        return validate(coupon, customer, subtotal);
    }

    /** For checkout: same checks, but the coupon row is locked until the order is saved so the limits cannot be beaten by a race. */
    @Transactional
    public Coupon validateForCheckout(String code, User customer, BigDecimal subtotal) {
        Optional<Coupon> coupon = couponRepository.lockByCode(code.trim());
        return validate(coupon, customer, subtotal);
    }

    @Transactional
    public void recordRedemption(Coupon coupon, User customer, Order order) {
        redemptionRepository.save(new CouponRedemption(coupon, customer, order));
    }

    private Coupon validate(Optional<Coupon> found, User customer, BigDecimal subtotal) {
        Coupon coupon = found.orElseThrow(() -> new InvalidCouponException("This coupon code does not exist"));
        reasonNotUsable(coupon, customer, subtotal).ifPresent(reason -> {
            throw new InvalidCouponException(reason);
        });
        return coupon;
    }

    /** Why this customer cannot use the coupon on this food total right now, in words they can read. Empty means they can. */
    @Transactional(readOnly = true)
    public Optional<String> reasonNotUsable(Coupon coupon, User customer, BigDecimal subtotal) {
        LocalDateTime now = LocalDateTime.now(clock);

        if (!coupon.isActive()) {
            return Optional.of("Coupon " + coupon.getCode() + " is no longer active");
        }
        if (now.isBefore(coupon.getValidFrom())) {
            return Optional.of("Coupon " + coupon.getCode() + " is not valid yet");
        }
        if (now.isAfter(coupon.getValidUntil())) {
            return Optional.of("Coupon " + coupon.getCode() + " has expired");
        }
        if (subtotal.compareTo(coupon.getMinOrderAmount()) < 0) {
            return Optional.of("Coupon " + coupon.getCode() + " needs a minimum order of "
                + coupon.getMinOrderAmount().toPlainString() + " (your items come to " + subtotal.toPlainString() + ")");
        }
        if (coupon.getUsageLimit() != null
            && redemptionRepository.countUses(coupon.getId(), OrderStatus.CANCELLED) >= coupon.getUsageLimit()) {
            return Optional.of("Coupon " + coupon.getCode() + " has been used up");
        }
        if (coupon.getPerUserLimit() != null
            && redemptionRepository.countUsesByUser(coupon.getId(), customer.getId(), OrderStatus.CANCELLED) >= coupon.getPerUserLimit()) {
            return Optional.of("You have already used coupon " + coupon.getCode()
                + (coupon.getPerUserLimit() == 1 ? "" : " " + coupon.getPerUserLimit() + " times"));
        }
        return Optional.empty();
    }
}
