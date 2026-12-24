package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.dto.QuoteResponse;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.InvalidCouponException;
import com.thali.model.ApprovalStatus;
import com.thali.model.Cart;
import com.thali.model.CartItem;
import com.thali.model.Coupon;
import com.thali.model.DiscountType;
import com.thali.model.MenuCategory;
import com.thali.model.MenuItem;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.pattern.strategy.discount.DiscountStrategyFactory;
import com.thali.pattern.strategy.discount.FlatDiscountStrategy;
import com.thali.pattern.strategy.discount.FreeDeliveryDiscountStrategy;
import com.thali.pattern.strategy.discount.PercentageDiscountStrategy;
import com.thali.repository.CartRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CartQuoteServiceTest {

    private static final String EMAIL = "asha@example.com";

    @Mock UserService userService;
    @Mock CartRepository cartRepository;
    @Mock CouponService couponService;

    private CartQuoteService service;
    private final User customer = withId(new User(EMAIL, "h", "Asha", Role.CUSTOMER), 5L);
    private Cart cart;

    @BeforeEach
    void setUp() {
        var factory = new DiscountStrategyFactory(List.of(new PercentageDiscountStrategy(), new FlatDiscountStrategy(), new FreeDeliveryDiscountStrategy()));
        service = new CartQuoteService(userService, cartRepository, couponService, new PriceCalculator(factory, new BigDecimal("0.05")));

        User owner = withId(new User("owner@example.com", "h", "Ravi", Role.RESTAURANT_OWNER), 7L);
        Restaurant restaurant = withId(new Restaurant(owner, "Spice Hub", "12 MG Road", "Pune"), 1L);
        restaurant.setApprovalStatus(ApprovalStatus.APPROVED);
        restaurant.setDeliveryFee(new BigDecimal("30.00"));
        MenuCategory category = withId(new MenuCategory(restaurant, "Mains", 0), 10L);
        MenuItem paneer = withId(new MenuItem(category, "Paneer Tikka", new BigDecimal("180.00")), 100L);
        MenuItem naan = withId(new MenuItem(category, "Naan", new BigDecimal("40.00")), 101L);

        cart = withId(new Cart(customer), 50L);
        cart.setRestaurant(restaurant);
        cart.addItem(new CartItem(cart, paneer, 2));  // 360.00
        cart.addItem(new CartItem(cart, naan, 1));    //  40.00  -> subtotal 400.00
    }

    private void cartExists() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.findByUserId(5L)).thenReturn(Optional.of(cart));
    }

    @Test
    void quoteWithoutACouponShowsTheFullItemizedBill() {
        cartExists();

        QuoteResponse quote = service.quote(EMAIL, null);

        assertThat(quote.restaurantName()).isEqualTo("Spice Hub");
        assertThat(quote.items()).extracting("name").containsExactly("Naan", "Paneer Tikka");
        assertThat(quote.breakdown().subtotal()).isEqualByComparingTo("400.00");
        assertThat(quote.breakdown().deliveryFee()).isEqualByComparingTo("30.00");
        assertThat(quote.breakdown().gstAmount()).isEqualByComparingTo("21.50");
        assertThat(quote.breakdown().total()).isEqualByComparingTo("451.50");
        verify(couponService, never()).validateForQuote(any(), any(), any());
    }

    @Test
    void blankCouponCodeMeansNoCoupon() {
        cartExists();

        assertThat(service.quote(EMAIL, "   ").breakdown().total()).isEqualByComparingTo("451.50");
        verify(couponService, never()).validateForQuote(any(), any(), any());
    }

    @Test
    void quoteWithAValidCouponAppliesItToTheFoodTotal() {
        cartExists();
        Coupon tenPercent = new Coupon("SAVE10", DiscountType.PERCENTAGE, new BigDecimal("10.00"),
            LocalDateTime.of(2026, 11, 1, 0, 0), LocalDateTime.of(2026, 11, 30, 0, 0));
        when(couponService.validateForQuote("SAVE10", customer, new BigDecimal("400.00"))).thenReturn(tenPercent);

        QuoteResponse quote = service.quote(EMAIL, "SAVE10");

        assertThat(quote.breakdown().couponCode()).isEqualTo("SAVE10");
        assertThat(quote.breakdown().discount()).isEqualByComparingTo("40.00");
        assertThat(quote.breakdown().taxableAmount()).isEqualByComparingTo("390.00");
        assertThat(quote.breakdown().gstAmount()).isEqualByComparingTo("19.50");
        assertThat(quote.breakdown().total()).isEqualByComparingTo("409.50");
    }

    @Test
    void anInvalidCouponIsPassedThroughWithItsReason() {
        cartExists();
        when(couponService.validateForQuote("OLD", customer, new BigDecimal("400.00")))
            .thenThrow(new InvalidCouponException("Coupon OLD has expired"));

        assertThatThrownBy(() -> service.quote(EMAIL, "OLD"))
            .isInstanceOf(InvalidCouponException.class)
            .hasMessage("Coupon OLD has expired");
    }

    @Test
    void emptyCartCannotBeQuoted() {
        cart.getItems().clear();
        cartExists();

        assertThatThrownBy(() -> service.quote(EMAIL, null))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessage("Your cart is empty");
    }

    @Test
    void customerWithoutACartCannotBeQuoted() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.findByUserId(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.quote(EMAIL, null)).isInstanceOf(BusinessRuleException.class);
    }
}
