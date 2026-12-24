package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.dto.CheckoutRequest;
import com.thali.dto.OrderResponse;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.InvalidCouponException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.Address;
import com.thali.model.ApprovalStatus;
import com.thali.model.Cart;
import com.thali.model.CartItem;
import com.thali.model.Coupon;
import com.thali.model.DiscountType;
import com.thali.model.MenuCategory;
import com.thali.model.MenuItem;
import com.thali.model.Order;
import com.thali.model.OrderItem;
import com.thali.model.OrderStatus;
import com.thali.model.PaymentMethod;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.AddressRepository;
import com.thali.repository.CartRepository;
import com.thali.repository.OrderRepository;
import com.thali.pattern.strategy.discount.DiscountStrategyFactory;
import com.thali.pattern.strategy.discount.FlatDiscountStrategy;
import com.thali.pattern.strategy.discount.FreeDeliveryDiscountStrategy;
import com.thali.pattern.strategy.discount.PercentageDiscountStrategy;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class CheckoutServiceTest {

    private static final String EMAIL = "asha@example.com";

    @Mock UserService userService;
    @Mock CartRepository cartRepository;
    @Mock AddressRepository addressRepository;
    @Mock OrderRepository orderRepository;
    @Mock PaymentService paymentService;
    @Mock OrderStatusService orderStatusService;
    @Mock OrderAssembler orderAssembler;
    @Mock CouponService couponService;

    private final PriceCalculator priceCalculator = new PriceCalculator(
        new DiscountStrategyFactory(List.of(new PercentageDiscountStrategy(), new FlatDiscountStrategy(), new FreeDeliveryDiscountStrategy())),
        new BigDecimal("0.05"));
    private CheckoutService checkoutService;

    private final User customer = withId(new User(EMAIL, "h", "Asha", Role.CUSTOMER), 5L);
    private final User owner = withId(new User("owner@example.com", "h", "Ravi", Role.RESTAURANT_OWNER), 7L);

    private Restaurant restaurant;
    private MenuItem paneer;   // 180.00
    private MenuItem naan;     // 40.00
    private Address address;
    private Cart cart;

    @BeforeEach
    void setUp() {
        checkoutService = new CheckoutService(userService, cartRepository, addressRepository, orderRepository, paymentService,
            orderStatusService, orderAssembler, couponService, priceCalculator);
        restaurant = withId(new Restaurant(owner, "Spice Hub", "12 MG Road", "Pune"), 1L);
        restaurant.setApprovalStatus(ApprovalStatus.APPROVED);
        restaurant.setDeliveryFee(new BigDecimal("30.00"));
        restaurant.setMinOrderAmount(new BigDecimal("100.00"));
        MenuCategory category = withId(new MenuCategory(restaurant, "Mains", 0), 10L);
        paneer = withId(new MenuItem(category, "Paneer Tikka", new BigDecimal("180.00")), 100L);
        naan = withId(new MenuItem(category, "Naan", new BigDecimal("40.00")), 101L);

        address = withId(new Address(customer, "Home", "4 FC Road", "Pune", "411004"), 20L);
        address.setLine2("Flat 4");

        cart = withId(new Cart(customer), 50L);
        cart.setRestaurant(restaurant);
        cart.addItem(new CartItem(cart, paneer, 2));
        cart.addItem(new CartItem(cart, naan, 1));
    }

    private static CheckoutRequest request(String notes) {
        return new CheckoutRequest(20L, PaymentMethod.UPI, notes, null);
    }

    private static CheckoutRequest requestWithCoupon(String couponCode) {
        return new CheckoutRequest(20L, PaymentMethod.UPI, null, couponCode);
    }

    private void stubHappyPath() {
        when(paymentService.openGatewayOrder(any(), any(), any())).thenReturn("order_Abc");
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.lockByUserId(5L)).thenReturn(Optional.of(cart));
        when(addressRepository.findByIdAndUserId(20L, 5L)).thenReturn(Optional.of(address));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> withId(invocation.getArgument(0, Order.class), 99L));
    }

    private Order savedOrder() {
        ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(captor.capture());
        return captor.getValue();
    }

    // ---- the happy path ----

    @Test
    void checkoutBuildsTheOrderFromTheCartWithServerCalculatedTotals() {
        stubHappyPath();
        OrderResponse expected = org.mockito.Mockito.mock(OrderResponse.class);
        when(orderAssembler.assemble(any(Order.class))).thenReturn(expected);

        OrderResponse result = checkoutService.checkout(EMAIL, request(" Ring the bell "));

        Order order = savedOrder();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(order.getCustomer()).isSameAs(customer);
        assertThat(order.getRestaurant()).isSameAs(restaurant);
        assertThat(order.getSubtotal()).isEqualByComparingTo("400.00");     // 2 x 180 + 1 x 40
        assertThat(order.getDeliveryFee()).isEqualByComparingTo("30.00");
        assertThat(order.getDiscountAmount()).isEqualByComparingTo("0");
        assertThat(order.getDeliveryDiscount()).isEqualByComparingTo("0");
        assertThat(order.getGstRate()).isEqualByComparingTo("0.05");
        assertThat(order.getGstAmount()).isEqualByComparingTo("21.50");     // (400 + 30) x 5%
        assertThat(order.getTotalAmount()).isEqualByComparingTo("451.50");
        assertThat(order.getCoupon()).isNull();
        assertThat(order.getCouponCode()).isNull();
        assertThat(order.getNotes()).isEqualTo("Ring the bell");
        assertThat(order.getDeliveryAddress()).isSameAs(address);
        assertThat(order.getDeliveryAddressSnapshot()).isEqualTo("4 FC Road, Flat 4, Pune 411004");
        assertThat(order.getItems()).extracting(OrderItem::getItemName, OrderItem::getQuantity)
            .containsExactly(org.assertj.core.groups.Tuple.tuple("Paneer Tikka", 2), org.assertj.core.groups.Tuple.tuple("Naan", 1));
        assertThat(result).isSameAs(expected);
    }

    @Test
    void checkoutCreatesAPendingPaymentForTheTotal() {
        stubHappyPath();

        checkoutService.checkout(EMAIL, request(null));

        // Razorpay is asked first, for the full bill and with a receipt built from the cart; the payment is recorded once the order exists
        Order order = savedOrder();
        verify(paymentService).openGatewayOrder(PaymentMethod.UPI, order.getTotalAmount(), "cart_50");
        verify(paymentService).createForOrder(order, PaymentMethod.UPI, "order_Abc");
        assertThat(order.getTotalAmount()).isEqualByComparingTo("451.50"); // the payment is for the full bill including GST
        assertThat(order.getId()).isEqualTo(99L);
    }

    @Test
    void checkoutRecordsTheFirstStatusHistoryRowAndEmptiesTheCart() {
        stubHappyPath();

        checkoutService.checkout(EMAIL, request(null));

        Order order = savedOrder(); // not inline: a verify() must not be nested inside another verify()
        verify(orderStatusService).recordPlaced(order, customer);
        assertThat(cart.getItems()).isEmpty();
        assertThat(cart.getRestaurant()).isNull();
    }

    @Test
    void blankNotesAreStoredAsNull() {
        stubHappyPath();

        checkoutService.checkout(EMAIL, request("   "));

        assertThat(savedOrder().getNotes()).isNull();
    }

    // ---- prices come from the server, at checkout time ----

    @Test
    void usesThePriceAtCheckoutNotThePriceWhenTheItemWasAddedToTheCart() {
        stubHappyPath();
        paneer.setPrice(new BigDecimal("200.00")); // the owner raised the price after the customer filled the cart

        checkoutService.checkout(EMAIL, request(null));

        Order order = savedOrder();
        assertThat(order.getSubtotal()).isEqualByComparingTo("440.00"); // 2 x 200 + 40
        assertThat(order.getGstAmount()).isEqualByComparingTo("23.50"); // (440 + 30) x 5%
        assertThat(order.getTotalAmount()).isEqualByComparingTo("493.50");
        assertThat(order.getItems().get(0).getUnitPrice()).isEqualByComparingTo("200.00");
    }

    @Test
    void laterMenuPriceChangesDoNotTouchThePlacedOrder() {
        stubHappyPath();
        checkoutService.checkout(EMAIL, request(null));
        Order order = savedOrder();

        paneer.setPrice(new BigDecimal("999.00"));
        paneer.setName("Renamed Dish");

        assertThat(order.getItems().get(0).getUnitPrice()).isEqualByComparingTo("180.00");
        assertThat(order.getItems().get(0).getItemName()).isEqualTo("Paneer Tikka");
        assertThat(order.getTotalAmount()).isEqualByComparingTo("451.50");
    }

    @Test
    void theRequestCannotCarryPrices() {
        // CheckoutRequest has exactly three fields; there is no way to send an amount.
        assertThat(CheckoutRequest.class.getRecordComponents()).extracting("name")
            .containsExactly("addressId", "paymentMethod", "notes", "couponCode");
    }

    // ---- coupons ----

    private Coupon coupon(DiscountType type, String value) {
        return withId(new Coupon("SAVE", type, new BigDecimal(value),
            java.time.LocalDateTime.of(2026, 11, 1, 0, 0), java.time.LocalDateTime.of(2026, 11, 30, 0, 0)), 3L);
    }

    @Test
    void percentageCouponReducesTheFoodAndTheGstBase() {
        stubHappyPath();
        Coupon tenPercent = coupon(DiscountType.PERCENTAGE, "10.00");
        when(couponService.validateForCheckout("SAVE", customer, new BigDecimal("400.00"))).thenReturn(tenPercent);

        checkoutService.checkout(EMAIL, requestWithCoupon("SAVE"));

        Order order = savedOrder();
        assertThat(order.getDiscountAmount()).isEqualByComparingTo("40.00");   // 10% of 400.00
        assertThat(order.getDeliveryDiscount()).isEqualByComparingTo("0.00");
        assertThat(order.getGstAmount()).isEqualByComparingTo("19.50");        // (360 + 30) x 5%
        assertThat(order.getTotalAmount()).isEqualByComparingTo("409.50");
        assertThat(order.getCoupon()).isSameAs(tenPercent);
        assertThat(order.getCouponCode()).isEqualTo("SAVE");
    }

    @Test
    void freeDeliveryCouponWaivesTheFeeAndItsGst() {
        stubHappyPath();
        when(couponService.validateForCheckout("SAVE", customer, new BigDecimal("400.00")))
            .thenReturn(coupon(DiscountType.FREE_DELIVERY, "0"));

        checkoutService.checkout(EMAIL, requestWithCoupon("SAVE"));

        Order order = savedOrder();
        assertThat(order.getDiscountAmount()).isEqualByComparingTo("0.00");
        assertThat(order.getDeliveryFee()).isEqualByComparingTo("30.00");      // the fee stays visible...
        assertThat(order.getDeliveryDiscount()).isEqualByComparingTo("30.00"); // ...and is waived
        assertThat(order.getGstAmount()).isEqualByComparingTo("20.00");        // 400 x 5%
        assertThat(order.getTotalAmount()).isEqualByComparingTo("420.00");
    }

    @Test
    void usingACouponRecordsTheRedemptionAfterTheOrderIsSaved() {
        stubHappyPath();
        Coupon flat = coupon(DiscountType.FLAT, "50.00");
        when(couponService.validateForCheckout("SAVE", customer, new BigDecimal("400.00"))).thenReturn(flat);

        checkoutService.checkout(EMAIL, requestWithCoupon("SAVE"));

        Order order = savedOrder();
        verify(couponService).recordRedemption(flat, customer, order);
        assertThat(order.getTotalAmount()).isEqualByComparingTo("399.00");     // (350 + 30) x 1.05
    }

    @Test
    void noCouponMeansNoValidationAndNoRedemption() {
        stubHappyPath();

        checkoutService.checkout(EMAIL, requestWithCoupon("   "));

        verify(couponService, never()).validateForCheckout(any(), any(), any());
        verify(couponService, never()).recordRedemption(any(), any(), any());
        assertThat(savedOrder().getTotalAmount()).isEqualByComparingTo("451.50");
    }

    @Test
    void anInvalidCouponStopsCheckoutBeforeAnythingIsSaved() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.lockByUserId(5L)).thenReturn(Optional.of(cart));
        when(addressRepository.findByIdAndUserId(20L, 5L)).thenReturn(Optional.of(address));
        when(couponService.validateForCheckout("OLD", customer, new BigDecimal("400.00")))
            .thenThrow(new InvalidCouponException("Coupon OLD has expired"));

        assertThatThrownBy(() -> checkoutService.checkout(EMAIL, requestWithCoupon("OLD")))
            .isInstanceOf(InvalidCouponException.class)
            .hasMessage("Coupon OLD has expired");
        nothingWasSaved();
        verify(couponService, never()).recordRedemption(any(), any(), any());
        assertThat(cart.getItems()).hasSize(2); // cart untouched
    }

    @Test
    void theCouponMinimumIsCheckedAgainstTheFoodTotalBeforeDiscount() {
        stubHappyPath();
        when(couponService.validateForCheckout("SAVE", customer, new BigDecimal("400.00")))
            .thenReturn(coupon(DiscountType.FLAT, "50.00"));

        checkoutService.checkout(EMAIL, requestWithCoupon("SAVE"));

        verify(couponService).validateForCheckout("SAVE", customer, new BigDecimal("400.00")); // 400.00, not 350.00 or 430.00
    }

    // ---- one transaction ----

    @Test
    void checkoutRunsInOneReadWriteTransaction() throws NoSuchMethodException {
        Transactional transactional = CheckoutService.class
            .getMethod("checkout", String.class, CheckoutRequest.class).getAnnotation(Transactional.class);

        assertThat(transactional).isNotNull();
        assertThat(transactional.readOnly()).isFalse();
    }

    // ---- refusals: nothing is saved ----

    @Test
    void emptyCartIsRefused() {
        cart.getItems().clear();
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.lockByUserId(5L)).thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> checkoutService.checkout(EMAIL, request(null)))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("empty");
        nothingWasSaved();
    }

    @Test
    void customerWithoutACartIsRefused() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.lockByUserId(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> checkoutService.checkout(EMAIL, request(null)))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("empty");
        nothingWasSaved();
    }

    @Test
    void closedRestaurantIsRefused() {
        restaurant.setOpen(false);
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.lockByUserId(5L)).thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> checkoutService.checkout(EMAIL, request(null)))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("closed");
        nothingWasSaved();
    }

    @Test
    void restaurantThatIsNoLongerApprovedOrActiveIsRefused() {
        restaurant.setActive(false);
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.lockByUserId(5L)).thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> checkoutService.checkout(EMAIL, request(null)))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("no longer taking orders");
        nothingWasSaved();
    }

    @Test
    void unavailableItemsAreNamedInTheError() {
        naan.setAvailable(false);
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.lockByUserId(5L)).thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> checkoutService.checkout(EMAIL, request(null)))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("Naan");
        nothingWasSaved();
        assertThat(cart.getItems()).hasSize(2); // the cart is untouched
    }

    @Test
    void someoneElsesAddressIsNotFound() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.lockByUserId(5L)).thenReturn(Optional.of(cart));
        when(addressRepository.findByIdAndUserId(20L, 5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> checkoutService.checkout(EMAIL, request(null)))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasMessageContaining("Address");
        nothingWasSaved();
    }

    @Test
    void belowTheMinimumOrderIsRefusedAndTheCartKept() {
        restaurant.setMinOrderAmount(new BigDecimal("500.00"));
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.lockByUserId(5L)).thenReturn(Optional.of(cart));
        when(addressRepository.findByIdAndUserId(20L, 5L)).thenReturn(Optional.of(address));

        assertThatThrownBy(() -> checkoutService.checkout(EMAIL, request(null)))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("minimum order");
        nothingWasSaved();
        assertThat(cart.getItems()).hasSize(2);
    }

    private void nothingWasSaved() {
        verify(orderRepository, never()).save(any());
        verify(paymentService, never()).createForOrder(any(), any(), any());
        verify(paymentService, never()).openGatewayOrder(any(), any(), any());
        verify(orderStatusService, never()).recordPlaced(any(), any());
    }
}
