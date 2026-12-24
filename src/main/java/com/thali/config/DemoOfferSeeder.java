package com.thali.config;

import com.thali.model.Coupon;
import com.thali.model.DiscountType;
import com.thali.repository.CouponRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Three public offers for the demo, one of each coupon type. A code that already exists is left alone, also when an admin switched it off. */
@Component
@Profile("demo")
@Order(3)
public class DemoOfferSeeder implements ApplicationRunner {

    private final CouponRepository couponRepository;

    public DemoOfferSeeder(CouponRepository couponRepository) {
        this.couponRepository = couponRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        add("THALI50", DiscountType.PERCENTAGE, "50", "199", "100", 1, "Half price on your food, once per customer");
        add("SHIPFREE", DiscountType.FREE_DELIVERY, "0", "299", null, null, "We pay the delivery, as often as you like");
        add("FLAT75", DiscountType.FLAT, "75", "499", null, 3, "For the bigger orders, up to three times");
    }

    private void add(String code, DiscountType type, String value, String minOrder, String maxDiscount, Integer perCustomer, String description) {
        if (couponRepository.existsByCodeIgnoreCase(code)) {
            return;
        }
        LocalDateTime today = LocalDate.now().atStartOfDay();
        Coupon coupon = new Coupon(code, type, new BigDecimal(value), today, today.plusYears(1));
        coupon.setDescription(description);
        coupon.setMinOrderAmount(new BigDecimal(minOrder));
        coupon.setMaxDiscount(maxDiscount == null ? null : new BigDecimal(maxDiscount));
        coupon.setPerUserLimit(perCustomer);
        coupon.setPublicOffer(true);
        couponRepository.save(coupon);
    }
}
