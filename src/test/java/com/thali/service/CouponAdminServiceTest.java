package com.thali.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.dto.CouponRequest;
import com.thali.dto.CouponResponse;
import com.thali.exception.BadRequestException;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.Coupon;
import com.thali.model.DiscountType;
import com.thali.repository.CouponRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CouponAdminServiceTest {

    private static final LocalDateTime FROM = LocalDateTime.of(2026, 11, 1, 0, 0);
    private static final LocalDateTime UNTIL = LocalDateTime.of(2026, 11, 30, 23, 59);

    @Mock CouponRepository couponRepository;
    @InjectMocks CouponAdminService service;

    private static CouponRequest request(String code, DiscountType type, String value, String minOrder, String maxDiscount) {
        return new CouponRequest(code, "desc", type,
            value == null ? null : new BigDecimal(value),
            minOrder == null ? null : new BigDecimal(minOrder),
            maxDiscount == null ? null : new BigDecimal(maxDiscount),
            FROM, UNTIL, 100, 1, null);
    }

    private Coupon savedCoupon() {
        ArgumentCaptor<Coupon> captor = ArgumentCaptor.forClass(Coupon.class);
        verify(couponRepository).save(captor.capture());
        return captor.getValue();
    }

    private void saveReturnsArgument() {
        when(couponRepository.save(any(Coupon.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void createsAPercentageCouponWithCapAndLimits() {
        saveReturnsArgument();

        CouponResponse response = service.create(request("  save10 ", DiscountType.PERCENTAGE, "10", "200", "100"));

        Coupon coupon = savedCoupon();
        assertThat(coupon.getCode()).isEqualTo("SAVE10"); // trimmed and upper-cased
        assertThat(coupon.getDiscountType()).isEqualTo(DiscountType.PERCENTAGE);
        assertThat(coupon.getDiscountValue()).isEqualByComparingTo("10");
        assertThat(coupon.getMinOrderAmount()).isEqualByComparingTo("200");
        assertThat(coupon.getMaxDiscount()).isEqualByComparingTo("100");
        assertThat(coupon.getUsageLimit()).isEqualTo(100);
        assertThat(coupon.getPerUserLimit()).isEqualTo(1);
        assertThat(coupon.isActive()).isTrue();
        assertThat(response.code()).isEqualTo("SAVE10");
    }

    /** Nobody should publish a private code by forgetting a field. */
    @Test
    void aCouponIsOnlyPublicWhenTheAdminSaysSo() {
        saveReturnsArgument();

        assertThat(service.create(request("PRIVATE", DiscountType.FLAT, "50", null, null)).publicOffer()).isFalse();
        assertThat(service.create(new CouponRequest("OPEN", null, DiscountType.FLAT, new BigDecimal("50"), null, null, FROM, UNTIL, null, null, true))
            .publicOffer()).isTrue();
    }

    @Test
    void createsAFlatCouponWithNoMinimumOrderByDefault() {
        saveReturnsArgument();

        service.create(request("FLAT50", DiscountType.FLAT, "50", null, null));

        assertThat(savedCoupon().getMinOrderAmount()).isEqualByComparingTo("0");
    }

    @Test
    void freeDeliveryCouponStoresZeroAsItsValue() {
        saveReturnsArgument();

        service.create(request("SHIPFREE", DiscountType.FREE_DELIVERY, null, "150", null));

        assertThat(savedCoupon().getDiscountValue()).isEqualByComparingTo("0");
    }

    @Test
    void duplicateCodeIgnoringCaseIsAConflict() {
        when(couponRepository.existsByCodeIgnoreCase("SAVE10")).thenReturn(true);

        assertThatThrownBy(() -> service.create(request("save10", DiscountType.PERCENTAGE, "10", null, null)))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("SAVE10");
        verify(couponRepository, never()).save(any());
    }

    // ---- per-type rules ----

    @Test
    void percentageNeedsAValueNotAbove100() {
        assertThatThrownBy(() -> service.create(request("P1", DiscountType.PERCENTAGE, null, null, null)))
            .isInstanceOf(BadRequestException.class).hasMessageContaining("between 0 and 100");
        assertThatThrownBy(() -> service.create(request("P2", DiscountType.PERCENTAGE, "100.01", null, null)))
            .isInstanceOf(BadRequestException.class).hasMessageContaining("between 0 and 100");
    }

    @Test
    void percentageOfExactly100IsAllowed() {
        saveReturnsArgument();

        service.create(request("ALLFREE", DiscountType.PERCENTAGE, "100", null, null));

        assertThat(savedCoupon().getDiscountValue()).isEqualByComparingTo("100");
    }

    @Test
    void flatNeedsAValueAndRejectsAMaxDiscount() {
        assertThatThrownBy(() -> service.create(request("F1", DiscountType.FLAT, null, null, null)))
            .isInstanceOf(BadRequestException.class).hasMessageContaining("needs a discountValue");
        assertThatThrownBy(() -> service.create(request("F2", DiscountType.FLAT, "50", null, "10")))
            .isInstanceOf(BadRequestException.class).hasMessageContaining("maxDiscount only applies to PERCENTAGE");
    }

    @Test
    void freeDeliveryRejectsAValueOrAMaxDiscount() {
        assertThatThrownBy(() -> service.create(request("D1", DiscountType.FREE_DELIVERY, "30", null, null)))
            .isInstanceOf(BadRequestException.class).hasMessageContaining("takes no discountValue");
        assertThatThrownBy(() -> service.create(request("D2", DiscountType.FREE_DELIVERY, null, null, "30")))
            .isInstanceOf(BadRequestException.class).hasMessageContaining("takes no discountValue");
    }

    @Test
    void validityWindowMustEndAfterItStarts() {
        CouponRequest backwards = new CouponRequest("BACK", null, DiscountType.FLAT, new BigDecimal("50"), null, null, UNTIL, FROM, null, null, null);
        CouponRequest zeroLength = new CouponRequest("ZERO", null, DiscountType.FLAT, new BigDecimal("50"), null, null, FROM, FROM, null, null, null);

        assertThatThrownBy(() -> service.create(backwards)).isInstanceOf(BadRequestException.class).hasMessageContaining("validUntil");
        assertThatThrownBy(() -> service.create(zeroLength)).isInstanceOf(BadRequestException.class);
        verify(couponRepository, never()).save(any());
    }

    // ---- list / deactivate ----

    @Test
    void deactivateSwitchesTheCouponOff() {
        Coupon coupon = new Coupon("SAVE10", DiscountType.PERCENTAGE, new BigDecimal("10"), FROM, UNTIL);
        when(couponRepository.findById(1L)).thenReturn(Optional.of(coupon));

        CouponResponse response = service.deactivate(1L);

        assertThat(coupon.isActive()).isFalse();
        assertThat(response.active()).isFalse();
    }

    @Test
    void deactivatingAnUnknownCouponIsNotFound() {
        when(couponRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deactivate(9L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void listReturnsAllCoupons() {
        when(couponRepository.findAll()).thenReturn(List.of(
            new Coupon("A", DiscountType.FLAT, new BigDecimal("5"), FROM, UNTIL),
            new Coupon("B", DiscountType.FREE_DELIVERY, BigDecimal.ZERO, FROM, UNTIL)));

        assertThat(service.list()).extracting(CouponResponse::code).containsExactly("A", "B");
    }
}
