package com.thali.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.thali.dto.PriceBreakdown;
import com.thali.model.Coupon;
import com.thali.model.DiscountType;
import com.thali.pattern.strategy.discount.DiscountStrategyFactory;
import com.thali.pattern.strategy.discount.FlatDiscountStrategy;
import com.thali.pattern.strategy.discount.FreeDeliveryDiscountStrategy;
import com.thali.pattern.strategy.discount.PercentageDiscountStrategy;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The whole bill, line by line, with exact amounts. GST is 5%, charged on (food after discount + delivery after waiver),
 * rounded half-up to 2 decimals.
 *
 *     taxable = (subtotal - discount) + (deliveryFee - deliveryDiscount)
 *     gst     = taxable x 5%
 *     total   = taxable + gst
 */
class PriceCalculatorTest {

    private static final LocalDateTime FROM = LocalDateTime.of(2026, 11, 1, 0, 0);
    private static final LocalDateTime UNTIL = LocalDateTime.of(2026, 11, 30, 23, 59);

    private final DiscountStrategyFactory factory = new DiscountStrategyFactory(List.of(
        new PercentageDiscountStrategy(), new FlatDiscountStrategy(), new FreeDeliveryDiscountStrategy()));
    private final PriceCalculator calculator = new PriceCalculator(factory, new BigDecimal("0.05"));

    private static BigDecimal money(String amount) {
        return new BigDecimal(amount);
    }

    private static Coupon coupon(String code, DiscountType type, String value, String maxDiscount) {
        Coupon coupon = new Coupon(code, type, money(value), FROM, UNTIL);
        if (maxDiscount != null) {
            coupon.setMaxDiscount(money(maxDiscount));
        }
        return coupon;
    }

    private PriceBreakdown bill(String subtotal, String fee, Coupon coupon) {
        return calculator.calculate(money(subtotal), money(fee), coupon);
    }

    private static void assertBill(PriceBreakdown bill, String subtotal, String discount, String discountedSubtotal,
                                   String deliveryFee, String deliveryDiscount, String deliveryCharged,
                                   String taxable, String gst, String total) {
        assertThat(bill.subtotal()).as("subtotal").isEqualByComparingTo(subtotal);
        assertThat(bill.discount()).as("discount").isEqualByComparingTo(discount);
        assertThat(bill.discountedSubtotal()).as("discountedSubtotal").isEqualByComparingTo(discountedSubtotal);
        assertThat(bill.deliveryFee()).as("deliveryFee").isEqualByComparingTo(deliveryFee);
        assertThat(bill.deliveryDiscount()).as("deliveryDiscount").isEqualByComparingTo(deliveryDiscount);
        assertThat(bill.deliveryCharged()).as("deliveryCharged").isEqualByComparingTo(deliveryCharged);
        assertThat(bill.taxableAmount()).as("taxableAmount").isEqualByComparingTo(taxable);
        assertThat(bill.gstAmount()).as("gstAmount").isEqualByComparingTo(gst);
        assertThat(bill.total()).as("total").isEqualByComparingTo(total);
    }

    // ---- no coupon ----

    @Test
    void foodPlusDeliveryPlusFivePercentGst() {
        PriceBreakdown bill = bill("400.00", "30.00", null);

        //            subtotal discount  after   fee    waived charged taxable  GST    total
        assertBill(bill, "400.00", "0.00", "400.00", "30.00", "0.00", "30.00", "430.00", "21.50", "451.50");
        assertThat(bill.couponCode()).isNull();
        assertThat(bill.gstRate()).isEqualByComparingTo("0.05");
    }

    @Test
    void freeRestaurantDeliveryStillGetsGstOnFood() {
        assertBill(bill("400.00", "0.00", null), "400.00", "0.00", "400.00", "0.00", "0.00", "0.00", "400.00", "20.00", "420.00");
    }

    // ---- PERCENTAGE ----

    @Test
    void percentageCouponTenPercent() {
        PriceBreakdown bill = bill("400.00", "30.00", coupon("SAVE10", DiscountType.PERCENTAGE, "10", null));

        // discount 40.00 -> food 360.00; delivery 30.00; taxable 390.00; GST 19.50; total 409.50
        assertBill(bill, "400.00", "40.00", "360.00", "30.00", "0.00", "30.00", "390.00", "19.50", "409.50");
        assertThat(bill.couponCode()).isEqualTo("SAVE10");
    }

    @Test
    void percentageCouponWithMaxDiscountCap() {
        PriceBreakdown bill = bill("400.00", "30.00", coupon("HALF", DiscountType.PERCENTAGE, "50", "120"));

        // 50% would be 200.00 but the cap is 120.00 -> food 280.00; taxable 310.00; GST 15.50; total 325.50
        assertBill(bill, "400.00", "120.00", "280.00", "30.00", "0.00", "30.00", "310.00", "15.50", "325.50");
    }

    @Test
    void percentageCouponWhereTheCapDoesNotBite() {
        PriceBreakdown bill = bill("400.00", "30.00", coupon("TEN", DiscountType.PERCENTAGE, "10", "100"));

        // 10% = 40.00 is below the cap of 100.00 -> same as without a cap
        assertBill(bill, "400.00", "40.00", "360.00", "30.00", "0.00", "30.00", "390.00", "19.50", "409.50");
    }

    @Test
    void hundredPercentOffStillPaysDeliveryAndItsGst() {
        PriceBreakdown bill = bill("200.00", "20.00", coupon("FREEFOOD", DiscountType.PERCENTAGE, "100", null));

        // food 0.00; delivery 20.00; taxable 20.00; GST 1.00; total 21.00
        assertBill(bill, "200.00", "200.00", "0.00", "20.00", "0.00", "20.00", "20.00", "1.00", "21.00");
    }

    // ---- FLAT ----

    @Test
    void flatCouponFiftyOff() {
        PriceBreakdown bill = bill("400.00", "30.00", coupon("FLAT50", DiscountType.FLAT, "50", null));

        // food 350.00; delivery 30.00; taxable 380.00; GST 19.00; total 399.00
        assertBill(bill, "400.00", "50.00", "350.00", "30.00", "0.00", "30.00", "380.00", "19.00", "399.00");
    }

    @Test
    void flatCouponLargerThanTheFoodIsCappedAtTheFoodTotal() {
        PriceBreakdown bill = bill("400.00", "30.00", coupon("BIG", DiscountType.FLAT, "500", null));

        // discount capped at 400.00 -> food 0.00; delivery 30.00; taxable 30.00; GST 1.50; total 31.50
        assertBill(bill, "400.00", "400.00", "0.00", "30.00", "0.00", "30.00", "30.00", "1.50", "31.50");
    }

    // ---- FREE_DELIVERY ----

    @Test
    void freeDeliveryCouponWaivesTheFeeAndSoItsGst() {
        PriceBreakdown bill = bill("400.00", "30.00", coupon("SHIPFREE", DiscountType.FREE_DELIVERY, "0", null));

        // food 400.00 untouched; delivery 30.00 waived; taxable 400.00; GST 20.00; total 420.00
        assertBill(bill, "400.00", "0.00", "400.00", "30.00", "30.00", "0.00", "400.00", "20.00", "420.00");
        assertThat(bill.couponCode()).isEqualTo("SHIPFREE");
    }

    @Test
    void freeDeliveryCouponOnAnAlreadyFreeDelivery() {
        assertBill(bill("400.00", "0.00", coupon("SHIPFREE", DiscountType.FREE_DELIVERY, "0", null)),
            "400.00", "0.00", "400.00", "0.00", "0.00", "0.00", "400.00", "20.00", "420.00");
    }

    // ---- GST rounding (half-up to 2 decimals) ----

    @ParameterizedTest(name = "taxable {0} -> GST {1}, total {2}")
    @CsvSource({
        "10.10, 0.51, 10.61",      // 0.505 rounds UP to 0.51 (half-up)
        "0.30, 0.02, 0.32",        // 0.015 rounds UP to 0.02
        "0.10, 0.01, 0.11",        // 0.005 rounds UP to 0.01
        "0.09, 0.00, 0.09",        // 0.0045 rounds down
        "10.30, 0.52, 10.82",      // 0.515 rounds UP to 0.52
        "99.99, 5.00, 104.99",     // 4.9995 rounds UP to 5.00
        "100.00, 5.00, 105.00",
        "1.00, 0.05, 1.05",
        "0.00, 0.00, 0.00"
    })
    void gstIsRoundedHalfUp(String foodOnly, String expectedGst, String expectedTotal) {
        PriceBreakdown bill = bill(foodOnly, "0.00", null);

        assertThat(bill.gstAmount()).isEqualByComparingTo(expectedGst);
        assertThat(bill.total()).isEqualByComparingTo(expectedTotal);
    }

    @Test
    void awkwardAmountsRoundCorrectlyAcrossTheWholeBill() {
        PriceBreakdown bill = bill("333.33", "29.99", null);

        // taxable 363.32; GST 18.166 -> 18.17; total 381.49
        assertBill(bill, "333.33", "0.00", "333.33", "29.99", "0.00", "29.99", "363.32", "18.17", "381.49");
    }

    @Test
    void percentageRoundingAndGstRoundingCombine() {
        PriceBreakdown bill = bill("333.33", "29.99", coupon("ODD", DiscountType.PERCENTAGE, "15", null));

        // discount 49.9995 -> 50.00; food 283.33; delivery 29.99; taxable 313.32; GST 15.666 -> 15.67; total 328.99
        assertBill(bill, "333.33", "50.00", "283.33", "29.99", "0.00", "29.99", "313.32", "15.67", "328.99");
    }

    // ---- other settings ----

    @Test
    void theGstRateIsConfigurable() {
        PriceCalculator eighteenPercent = new PriceCalculator(factory, new BigDecimal("0.18"));

        PriceBreakdown bill = eighteenPercent.calculate(money("400.00"), money("30.00"), null);

        // taxable 430.00 x 18% = 77.40; total 507.40
        assertThat(bill.gstAmount()).isEqualByComparingTo("77.40");
        assertThat(bill.total()).isEqualByComparingTo("507.40");
        assertThat(bill.gstRate()).isEqualByComparingTo("0.18");
    }

    @Test
    void zeroGstRateChargesNoTax() {
        PriceBreakdown bill = new PriceCalculator(factory, BigDecimal.ZERO).calculate(money("400.00"), money("30.00"), null);

        assertThat(bill.gstAmount()).isEqualByComparingTo("0.00");
        assertThat(bill.total()).isEqualByComparingTo("430.00");
    }

    // ---- shape of the result ----

    @Test
    void everyMoneyAmountHasExactlyTwoDecimals() {
        PriceBreakdown bill = calculator.calculate(money("400"), money("30"), coupon("FLAT50", DiscountType.FLAT, "50", null));

        assertThat(List.of(bill.subtotal(), bill.discount(), bill.discountedSubtotal(), bill.deliveryFee(), bill.deliveryDiscount(),
            bill.deliveryCharged(), bill.taxableAmount(), bill.gstAmount(), bill.total()))
            .allSatisfy(amount -> assertThat(amount.scale()).isEqualTo(2));
    }

    @Test
    void theBillAlwaysAddsUp() {
        String[][] cases = {
            {"400.00", "30.00"}, {"0.00", "30.00"}, {"1.00", "0.00"}, {"333.33", "29.99"}, {"99999.99", "49.99"}, {"12.34", "5.67"}};
        Coupon[] coupons = {
            null,
            coupon("P", DiscountType.PERCENTAGE, "33.33", "75"),
            coupon("F", DiscountType.FLAT, "17.25", null),
            coupon("D", DiscountType.FREE_DELIVERY, "0", null)};

        for (String[] amounts : cases) {
            for (Coupon coupon : coupons) {
                PriceBreakdown bill = bill(amounts[0], amounts[1], coupon);

                assertThat(bill.discountedSubtotal()).isEqualByComparingTo(bill.subtotal().subtract(bill.discount()));
                assertThat(bill.deliveryCharged()).isEqualByComparingTo(bill.deliveryFee().subtract(bill.deliveryDiscount()));
                assertThat(bill.taxableAmount()).isEqualByComparingTo(bill.discountedSubtotal().add(bill.deliveryCharged()));
                assertThat(bill.total()).isEqualByComparingTo(bill.taxableAmount().add(bill.gstAmount()));
                assertThat(bill.discount()).isBetween(BigDecimal.ZERO, bill.subtotal());
                assertThat(bill.deliveryDiscount()).isBetween(BigDecimal.ZERO, bill.deliveryFee());
            }
        }
    }
}
