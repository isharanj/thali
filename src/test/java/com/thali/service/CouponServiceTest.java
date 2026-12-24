package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.exception.InvalidCouponException;
import com.thali.model.Coupon;
import com.thali.model.CouponRedemption;
import com.thali.model.DiscountType;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.CouponRedemptionRepository;
import com.thali.repository.CouponRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Every coupon rule: exists, active, started, not expired, minimum order, overall limit, per-customer limit. */
@ExtendWith(MockitoExtension.class)
class CouponServiceTest {

    private static final LocalDateTime VALID_FROM = LocalDateTime.of(2026, 11, 1, 0, 0);
    private static final LocalDateTime VALID_UNTIL = LocalDateTime.of(2026, 11, 30, 23, 59, 59);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 10, 12, 0);

    @Mock CouponRepository couponRepository;
    @Mock CouponRedemptionRepository redemptionRepository;

    private final User customer = withId(new User("asha@example.com", "h", "Asha", Role.CUSTOMER), 5L);
    private Coupon coupon;

    private static CouponService serviceAt(CouponRepository couponRepository, CouponRedemptionRepository redemptionRepository, LocalDateTime now) {
        Clock clock = Clock.fixed(now.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        return new CouponService(couponRepository, redemptionRepository, clock);
    }

    private CouponService service() {
        return serviceAt(couponRepository, redemptionRepository, NOW);
    }

    @BeforeEach
    void setUp() {
        coupon = withId(new Coupon("SAVE10", DiscountType.PERCENTAGE, new BigDecimal("10.00"), VALID_FROM, VALID_UNTIL), 1L);
        coupon.setMinOrderAmount(new BigDecimal("200.00"));
    }

    private void found() {
        when(couponRepository.findByCodeIgnoreCase("SAVE10")).thenReturn(Optional.of(coupon));
    }

    private Coupon validate(CouponService service, String subtotal) {
        return service.validateForQuote("SAVE10", customer, new BigDecimal(subtotal));
    }

    // ---- the happy path ----

    @Test
    void validCouponIsReturned() {
        found();

        assertThat(validate(service(), "400.00")).isSameAs(coupon);
    }

    @Test
    void codeIsMatchedIgnoringSurroundingSpacesAndCase() {
        when(couponRepository.findByCodeIgnoreCase("save10")).thenReturn(Optional.of(coupon));

        assertThat(service().validateForQuote("  save10 ", customer, new BigDecimal("400.00"))).isSameAs(coupon);
    }

    // ---- exists / active ----

    @Test
    void unknownCodeIsRefused() {
        when(couponRepository.findByCodeIgnoreCase("NOPE")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().validateForQuote("NOPE", customer, new BigDecimal("400.00")))
            .isInstanceOf(InvalidCouponException.class)
            .hasMessage("This coupon code does not exist");
    }

    @Test
    void switchedOffCouponIsRefused() {
        coupon.setActive(false);
        found();

        assertThatThrownBy(() -> validate(service(), "400.00"))
            .isInstanceOf(InvalidCouponException.class)
            .hasMessage("Coupon SAVE10 is no longer active");
    }

    // ---- expiry ----

    @Test
    void couponNotStartedYetIsRefused() {
        found();
        CouponService early = serviceAt(couponRepository, redemptionRepository, VALID_FROM.minusSeconds(1));

        assertThatThrownBy(() -> validate(early, "400.00"))
            .isInstanceOf(InvalidCouponException.class)
            .hasMessage("Coupon SAVE10 is not valid yet");
    }

    @Test
    void couponIsValidFromTheExactStartInstant() {
        found();

        assertThat(validate(serviceAt(couponRepository, redemptionRepository, VALID_FROM), "400.00")).isSameAs(coupon);
    }

    @Test
    void couponIsStillValidAtTheExactExpiryInstant() {
        found();

        assertThat(validate(serviceAt(couponRepository, redemptionRepository, VALID_UNTIL), "400.00")).isSameAs(coupon);
    }

    @Test
    void couponIsExpiredOneSecondAfterTheExpiryInstant() {
        found();
        CouponService late = serviceAt(couponRepository, redemptionRepository, VALID_UNTIL.plusSeconds(1));

        assertThatThrownBy(() -> validate(late, "400.00"))
            .isInstanceOf(InvalidCouponException.class)
            .hasMessage("Coupon SAVE10 has expired");
    }

    // ---- minimum order value ----

    @Test
    void orderOneCentBelowTheMinimumIsRefusedWithTheExactFigures() {
        found();

        assertThatThrownBy(() -> validate(service(), "199.99"))
            .isInstanceOf(InvalidCouponException.class)
            .hasMessage("Coupon SAVE10 needs a minimum order of 200.00 (your items come to 199.99)");
    }

    @Test
    void orderExactlyAtTheMinimumIsAccepted() {
        found();

        assertThat(validate(service(), "200.00")).isSameAs(coupon);
    }

    @Test
    void couponWithoutAMinimumAcceptsAnyAmount() {
        coupon.setMinOrderAmount(BigDecimal.ZERO);
        found();

        assertThat(validate(service(), "0.01")).isSameAs(coupon);
    }

    // ---- overall usage limit ----

    @Test
    void couponUsedUpEverywhereIsRefused() {
        coupon.setUsageLimit(100);
        found();
        when(redemptionRepository.countUses(1L, OrderStatus.CANCELLED)).thenReturn(100L);

        assertThatThrownBy(() -> validate(service(), "400.00"))
            .isInstanceOf(InvalidCouponException.class)
            .hasMessage("Coupon SAVE10 has been used up");
    }

    @Test
    void lastRemainingUseIsStillAccepted() {
        coupon.setUsageLimit(100);
        found();
        when(redemptionRepository.countUses(1L, OrderStatus.CANCELLED)).thenReturn(99L);

        assertThat(validate(service(), "400.00")).isSameAs(coupon);
    }

    @Test
    void cancelledOrdersDoNotCountTowardsTheLimit() {
        coupon.setUsageLimit(1);
        found();
        when(redemptionRepository.countUses(1L, OrderStatus.CANCELLED)).thenReturn(0L); // the only use was on a cancelled order

        assertThat(validate(service(), "400.00")).isSameAs(coupon);
        verify(redemptionRepository).countUses(1L, OrderStatus.CANCELLED); // CANCELLED is the status the count ignores
    }

    @Test
    void noLimitMeansNoCounting() {
        found();

        validate(service(), "400.00");

        verify(redemptionRepository, never()).countUses(any(), any());
        verify(redemptionRepository, never()).countUsesByUser(any(), any(), any());
    }

    // ---- per-customer limit ----

    @Test
    void singleUseCouponAlreadyUsedByThisCustomerIsRefused() {
        coupon.setPerUserLimit(1);
        found();
        when(redemptionRepository.countUsesByUser(1L, 5L, OrderStatus.CANCELLED)).thenReturn(1L);

        assertThatThrownBy(() -> validate(service(), "400.00"))
            .isInstanceOf(InvalidCouponException.class)
            .hasMessage("You have already used coupon SAVE10");
    }

    @Test
    void multiUseCouponMentionsTheLimitWhenReached() {
        coupon.setPerUserLimit(3);
        found();
        when(redemptionRepository.countUsesByUser(1L, 5L, OrderStatus.CANCELLED)).thenReturn(3L);

        assertThatThrownBy(() -> validate(service(), "400.00"))
            .isInstanceOf(InvalidCouponException.class)
            .hasMessage("You have already used coupon SAVE10 3 times");
    }

    @Test
    void customerStillBelowTheirLimitIsAccepted() {
        coupon.setPerUserLimit(3);
        found();
        when(redemptionRepository.countUsesByUser(1L, 5L, OrderStatus.CANCELLED)).thenReturn(2L);

        assertThat(validate(service(), "400.00")).isSameAs(coupon);
    }

    @Test
    void anotherCustomersUsesDoNotCountAgainstMe() {
        coupon.setPerUserLimit(1);
        found();
        when(redemptionRepository.countUsesByUser(1L, 5L, OrderStatus.CANCELLED)).thenReturn(0L);

        assertThat(validate(service(), "400.00")).isSameAs(coupon);
        verify(redemptionRepository, never()).countUsesByUser(any(), org.mockito.ArgumentMatchers.eq(99L), any());
    }

    // ---- the order the rules are checked in ----

    @Test
    void ruleOrderReportsExpiryBeforeMinimumOrderBeforeLimits() {
        coupon.setUsageLimit(1);
        coupon.setPerUserLimit(1);
        found();
        CouponService late = serviceAt(couponRepository, redemptionRepository, VALID_UNTIL.plusDays(1));

        assertThatThrownBy(() -> validate(late, "1.00"))   // expired AND too small AND (would be) used up: expiry is reported
            .hasMessage("Coupon SAVE10 has expired");
        assertThatThrownBy(() -> validate(service(), "1.00")) // too small is reported before any counting
            .hasMessageContaining("minimum order");
        verify(redemptionRepository, never()).countUses(any(), any());
    }

    // ---- checkout variant ----

    @Test
    void checkoutLocksTheCouponRowAndAppliesTheSameRules() {
        when(couponRepository.lockByCode("SAVE10")).thenReturn(Optional.of(coupon));

        assertThat(service().validateForCheckout("SAVE10", customer, new BigDecimal("400.00"))).isSameAs(coupon);
        verify(couponRepository, never()).findByCodeIgnoreCase(any());
    }

    @Test
    void checkoutRefusesAnExpiredCouponToo() {
        when(couponRepository.lockByCode("SAVE10")).thenReturn(Optional.of(coupon));
        CouponService late = serviceAt(couponRepository, redemptionRepository, VALID_UNTIL.plusDays(1));

        assertThatThrownBy(() -> late.validateForCheckout("SAVE10", customer, new BigDecimal("400.00")))
            .isInstanceOf(InvalidCouponException.class)
            .hasMessage("Coupon SAVE10 has expired");
    }

    // ---- recording a use ----

    @Test
    void recordRedemptionSavesTheUseOfTheCouponOnTheOrder() {
        Restaurant restaurant = new Restaurant(customer, "Spice Hub", "12 MG Road", "Pune");
        Order order = withId(new Order(customer, restaurant, "4 FC Road"), 42L);

        service().recordRedemption(coupon, customer, order);

        ArgumentCaptor<CouponRedemption> saved = ArgumentCaptor.forClass(CouponRedemption.class);
        verify(redemptionRepository).save(saved.capture());
        assertThat(saved.getValue().getCoupon()).isSameAs(coupon);
        assertThat(saved.getValue().getUser()).isSameAs(customer);
        assertThat(saved.getValue().getOrder()).isSameAs(order);
    }
}
