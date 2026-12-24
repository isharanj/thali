package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.thali.dto.CartOfferResponse;
import com.thali.dto.OfferResponse;
import com.thali.model.Cart;
import com.thali.model.CartItem;
import com.thali.model.Coupon;
import com.thali.model.DiscountType;
import com.thali.model.MenuCategory;
import com.thali.model.MenuItem;
import com.thali.model.OrderStatus;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.pattern.strategy.discount.DiscountStrategyFactory;
import com.thali.pattern.strategy.discount.FlatDiscountStrategy;
import com.thali.pattern.strategy.discount.FreeDeliveryDiscountStrategy;
import com.thali.pattern.strategy.discount.PercentageDiscountStrategy;
import com.thali.repository.CartRepository;
import com.thali.repository.CouponRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OfferServiceTest {

    private static final String EMAIL = "asha@example.com";
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 10, 12, 0);

    @Mock CouponRepository couponRepository;
    @Mock CartRepository cartRepository;
    @Mock UserService userService;
    @Mock CouponService couponService;

    private OfferService service;
    private final User customer = withId(new User(EMAIL, "h", "Asha", Role.CUSTOMER), 5L);
    private Cart cart;

    @BeforeEach
    void setUp() {
        var factory = new DiscountStrategyFactory(List.of(new PercentageDiscountStrategy(), new FlatDiscountStrategy(), new FreeDeliveryDiscountStrategy()));
        service = new OfferService(couponRepository, cartRepository, userService, couponService,
            new PriceCalculator(factory, new BigDecimal("0.05")), Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC));

        User owner = withId(new User("owner@example.com", "h", "Ravi", Role.RESTAURANT_OWNER), 7L);
        Restaurant restaurant = withId(new Restaurant(owner, "Spice Hub", "12 MG Road", "Pune"), 1L);
        restaurant.setDeliveryFee(new BigDecimal("30.00"));
        MenuItem paneer = withId(new MenuItem(withId(new MenuCategory(restaurant, "Mains", 0), 10L), "Paneer Tikka", new BigDecimal("200.00")), 100L);
        cart = withId(new Cart(customer), 50L);
        cart.setRestaurant(restaurant);
        cart.addItem(new CartItem(cart, paneer, 2)); // 400.00 food + 30.00 delivery + 5% GST = 451.50
    }

    private static Coupon coupon(String code, DiscountType type, String value, String minOrder) {
        Coupon coupon = new Coupon(code, type, new BigDecimal(value), NOW.minusDays(1), NOW.plusDays(1));
        coupon.setMinOrderAmount(new BigDecimal(minOrder));
        return coupon;
    }

    private void currentOffersAre(Coupon... coupons) {
        when(couponRepository.findPublicOffers(NOW, OrderStatus.CANCELLED)).thenReturn(List.of(coupons));
    }

    @Test
    void listsTheOffersRunningRightNowWithoutNeedingACustomer() {
        currentOffersAre(coupon("FLAT50", DiscountType.FLAT, "50", "100"));

        assertThat(service.listCurrent()).extracting(OfferResponse::code).containsExactly("FLAT50");
        verifyNoInteractions(userService, cartRepository, couponService);
    }

    @Test
    void forACartTheBiggestSavingComesFirstAndUnusableOffersLast() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.findByUserId(5L)).thenReturn(Optional.of(cart));
        Coupon farAway = coupon("BIG", DiscountType.FLAT, "300", "2000");
        Coupon close = coupon("NEAR", DiscountType.FLAT, "75", "499");
        Coupon delivery = coupon("SHIPFREE", DiscountType.FREE_DELIVERY, "0", "299");
        Coupon half = coupon("HALF", DiscountType.PERCENTAGE, "50", "199");
        half.setMaxDiscount(new BigDecimal("100.00"));
        currentOffersAre(farAway, close, delivery, half);
        when(couponService.reasonNotUsable(any(), eq(customer), any())).thenReturn(Optional.empty());
        when(couponService.reasonNotUsable(eq(farAway), eq(customer), any())).thenReturn(Optional.of("too small"));
        when(couponService.reasonNotUsable(eq(close), eq(customer), any())).thenReturn(Optional.of("too small"));

        List<CartOfferResponse> offers = service.listForCart(EMAIL);

        assertThat(offers).extracting(cartOffer -> cartOffer.offer().code()).containsExactly("HALF", "SHIPFREE", "NEAR", "BIG");
        assertThat(offers.get(0).saving()).isEqualByComparingTo("105.00"); // 100.00 off, and no GST on it
        assertThat(offers.get(1).saving()).isEqualByComparingTo("31.50");  // the 30.00 fee and its GST
        assertThat(offers.get(2)).satisfies(near -> {
            assertThat(near.usable()).isFalse();
            assertThat(near.saving()).isNull();
            assertThat(near.reason()).isEqualTo("too small");
        });
    }

    @Test
    void anEmptyOrMissingCartHasNoOffers() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.findByUserId(5L)).thenReturn(Optional.empty(), Optional.of(new Cart(customer)));

        assertThat(service.listForCart(EMAIL)).isEmpty();
        assertThat(service.listForCart(EMAIL)).isEmpty();
    }
}
