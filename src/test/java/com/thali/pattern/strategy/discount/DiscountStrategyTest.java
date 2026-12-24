package com.thali.pattern.strategy.discount;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thali.model.Coupon;
import com.thali.model.DiscountType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Each strategy on its own, with exact amounts worked out by hand. */
class DiscountStrategyTest {

    private static final LocalDateTime FROM = LocalDateTime.of(2026, 11, 1, 0, 0);
    private static final LocalDateTime UNTIL = LocalDateTime.of(2026, 11, 30, 23, 59);

    private static BigDecimal money(String amount) {
        return new BigDecimal(amount);
    }

    private static Coupon coupon(DiscountType type, String value, String maxDiscount) {
        Coupon coupon = new Coupon("TEST", type, money(value), FROM, UNTIL);
        if (maxDiscount != null) {
            coupon.setMaxDiscount(money(maxDiscount));
        }
        return coupon;
    }

    @Nested
    class Percentage {

        private final PercentageDiscountStrategy strategy = new PercentageDiscountStrategy();

        private Discount apply(String subtotal, String percent, String max) {
            return strategy.calculate(money(subtotal), money("30.00"), coupon(DiscountType.PERCENTAGE, percent, max));
        }

        @ParameterizedTest(name = "{1}% of {0} = {2}")
        @CsvSource({
            "400.00, 10, 40.00",         // 400 x 10 / 100
            "400.00, 25, 100.00",
            "400.00, 100, 400.00",       // the whole bill
            "250.00, 20, 50.00",
            "399.99, 10, 40.00",         // 39.999 rounds up to 40.00
            "333.33, 15, 50.00",         // 49.9995 rounds up to 50.00
            "33.33, 12.5, 4.17",         // 4.16625 rounds up to 4.17
            "0.05, 10, 0.01",            // 0.005 rounds HALF UP to 0.01 (not to even)
            "0.04, 10, 0.00",            // 0.004 rounds down
            "100.00, 33.33, 33.33",      // 33.33 exactly
            "99.99, 50, 50.00",          // 49.995 rounds up to 50.00
            "0.00, 10, 0.00"             // nothing to discount
        })
        void percentOfTheFoodRoundedHalfUpToTwoDecimals(String subtotal, String percent, String expected) {
            Discount discount = apply(subtotal, percent, null);

            assertThat(discount.itemDiscount()).isEqualByComparingTo(expected);
            assertThat(discount.itemDiscount().scale()).isEqualTo(2);
        }

        @ParameterizedTest(name = "50% of 400.00 = 200.00, capped at {0} -> {1}")
        @CsvSource({
            "120.00, 120.00",   // cap below the percentage: the cap wins
            "200.00, 200.00",   // cap equal to the percentage
            "250.00, 200.00",   // cap above the percentage: no effect
            "0.01, 0.01"
        })
        void maxDiscountCapsThePercentage(String max, String expected) {
            assertThat(apply("400.00", "50", max).itemDiscount()).isEqualByComparingTo(expected);
        }

        @Test
        void noMaxDiscountMeansNoCap() {
            assertThat(apply("10000.00", "50", null).itemDiscount()).isEqualByComparingTo("5000.00");
        }

        @Test
        void neverMoreThanTheFoodTotalEvenWithAHugeCap() {
            assertThat(apply("400.00", "100", "99999.00").itemDiscount()).isEqualByComparingTo("400.00");
        }

        @Test
        void leavesTheDeliveryFeeAlone() {
            assertThat(apply("400.00", "10", null).deliveryDiscount()).isEqualByComparingTo("0.00");
        }

        @Test
        void reportsItsType() {
            assertThat(strategy.type()).isEqualTo(DiscountType.PERCENTAGE);
        }
    }

    @Nested
    class Flat {

        private final FlatDiscountStrategy strategy = new FlatDiscountStrategy();

        private Discount apply(String subtotal, String amount) {
            return strategy.calculate(money(subtotal), money("30.00"), coupon(DiscountType.FLAT, amount, null));
        }

        @ParameterizedTest(name = "{1} off {0} = {2}")
        @CsvSource({
            "400.00, 50.00, 50.00",
            "400.00, 50.5, 50.50",
            "400.00, 400.00, 400.00",   // exactly the food total
            "400.00, 500.00, 400.00",   // more than the food total: capped at the food total
            "0.01, 100.00, 0.01",
            "0.00, 100.00, 0.00"
        })
        void fixedAmountCappedAtTheFoodTotal(String subtotal, String amount, String expected) {
            Discount discount = apply(subtotal, amount);

            assertThat(discount.itemDiscount()).isEqualByComparingTo(expected);
            assertThat(discount.itemDiscount().scale()).isEqualTo(2);
        }

        @Test
        void leavesTheDeliveryFeeAlone() {
            assertThat(apply("400.00", "50.00").deliveryDiscount()).isEqualByComparingTo("0.00");
        }

        @Test
        void reportsItsType() {
            assertThat(strategy.type()).isEqualTo(DiscountType.FLAT);
        }
    }

    @Nested
    class FreeDelivery {

        private final FreeDeliveryDiscountStrategy strategy = new FreeDeliveryDiscountStrategy();

        private Discount apply(String subtotal, String deliveryFee) {
            return strategy.calculate(money(subtotal), money(deliveryFee), coupon(DiscountType.FREE_DELIVERY, "0", null));
        }

        @ParameterizedTest(name = "fee {0} waived completely")
        @CsvSource({"30.00", "49.99", "0.01", "0.00", "30"})
        void wholeDeliveryFeeIsWaived(String fee) {
            Discount discount = apply("400.00", fee);

            assertThat(discount.deliveryDiscount()).isEqualByComparingTo(fee);
            assertThat(discount.deliveryDiscount().scale()).isEqualTo(2);
        }

        @Test
        void leavesTheFoodPriceAlone() {
            assertThat(apply("400.00", "30.00").itemDiscount()).isEqualByComparingTo("0.00");
        }

        @Test
        void doesNotDependOnTheFoodTotal() {
            assertThat(apply("1.00", "30.00").deliveryDiscount()).isEqualByComparingTo("30.00");
            assertThat(apply("9999.00", "30.00").deliveryDiscount()).isEqualByComparingTo("30.00");
        }

        @Test
        void reportsItsType() {
            assertThat(strategy.type()).isEqualTo(DiscountType.FREE_DELIVERY);
        }
    }

    @Nested
    class Factory {

        private final List<DiscountStrategy> all = List.of(
            new PercentageDiscountStrategy(), new FlatDiscountStrategy(), new FreeDeliveryDiscountStrategy());

        @Test
        void picksTheStrategyMatchingTheCouponType() {
            DiscountStrategyFactory factory = new DiscountStrategyFactory(all);

            assertThat(factory.strategyFor(DiscountType.PERCENTAGE)).isInstanceOf(PercentageDiscountStrategy.class);
            assertThat(factory.strategyFor(DiscountType.FLAT)).isInstanceOf(FlatDiscountStrategy.class);
            assertThat(factory.strategyFor(DiscountType.FREE_DELIVERY)).isInstanceOf(FreeDeliveryDiscountStrategy.class);
        }

        @Test
        void startupFailsIfACouponTypeHasNoStrategy() {
            List<DiscountStrategy> incomplete = List.of(new PercentageDiscountStrategy(), new FlatDiscountStrategy());

            assertThatThrownBy(() -> new DiscountStrategyFactory(incomplete))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FREE_DELIVERY");
        }

        @Test
        void startupFailsIfTwoStrategiesClaimTheSameType() {
            List<DiscountStrategy> duplicated = List.of(new PercentageDiscountStrategy(), new PercentageDiscountStrategy(),
                new FlatDiscountStrategy(), new FreeDeliveryDiscountStrategy());

            assertThatThrownBy(() -> new DiscountStrategyFactory(duplicated))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PERCENTAGE");
        }
    }
}
