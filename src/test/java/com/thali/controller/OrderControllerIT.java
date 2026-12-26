package com.thali.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.thali.model.Address;
import com.thali.model.ApprovalStatus;
import com.thali.model.Coupon;
import com.thali.model.DiscountType;
import com.thali.model.MenuItem;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.Payment;
import com.thali.model.PaymentStatus;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.CouponRedemptionRepository;
import com.thali.repository.PaymentRepository;
import com.thali.support.AbstractApiIT;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@AutoConfigureMockMvc
@Transactional
class OrderControllerIT extends AbstractApiIT {

    private static final String ORDERS = "/api/orders";
    private static final String CART = "/api/cart/items";

    @Autowired PaymentRepository paymentRepository;

    @PersistenceContext EntityManager entityManager;

    private User customer;
    private User owner;
    private Restaurant restaurant;
    private MenuItem paneer;
    private MenuItem naan;
    private Address address;

    @BeforeEach
    void setUp() {
        customer = createUser("customer@example.com", Role.CUSTOMER);
        owner = createUser("owner@example.com", Role.RESTAURANT_OWNER);
        restaurant = createRestaurant(owner, "Spice Hub", "Pune", ApprovalStatus.APPROVED);
        restaurant.setDeliveryFee(new BigDecimal("30.00"));
        restaurant.setMinOrderAmount(new BigDecimal("100.00"));
        restaurantRepository.save(restaurant);
        var category = createCategory(restaurant, "Mains");
        paneer = createItem(category, "Paneer Tikka", "180.00", true, true);
        naan = createItem(category, "Naan", "40.00", true, true);
        address = createAddress(customer);
    }

    private void addToCart(User user, MenuItem item, int quantity) throws Exception {
        doPost(CART, user, "{\"menuItemId\":" + item.getId() + ",\"quantity\":" + quantity + "}").andExpect(status().isOk());
    }

    private String checkoutBody() {
        return "{\"addressId\":" + address.getId() + ",\"paymentMethod\":\"UPI\",\"notes\":\"Ring the bell\"}";
    }

    private long placeOrder() throws Exception {
        addToCart(customer, paneer, 2);
        addToCart(customer, naan, 1);
        String body = doPost(ORDERS, customer, checkoutBody()).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    // ---- who may order ----

    @Test
    void anonymousIs401AndOtherRolesAre403() throws Exception {
        doGet(ORDERS, null).andExpect(status().isUnauthorized());
        doPost(ORDERS, null, checkoutBody()).andExpect(status().isUnauthorized());
        doPost(ORDERS, owner, checkoutBody()).andExpect(status().isForbidden());
        doGet(ORDERS, createUser("rider@example.com", Role.DELIVERY_PARTNER)).andExpect(status().isForbidden());
        doGet(ORDERS, createUser("admin@example.com", Role.ADMIN)).andExpect(status().isForbidden());
    }

    // ---- checkout ----

    @Test
    void checkoutTurnsTheCartIntoAnOrderWithServerCalculatedTotals() throws Exception {
        addToCart(customer, paneer, 2);
        addToCart(customer, naan, 1);

        doPost(ORDERS, customer, checkoutBody())
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PLACED"))
            .andExpect(jsonPath("$.restaurantName").value("Spice Hub"))
            .andExpect(jsonPath("$.breakdown.subtotal").value(400.0))        // 2 x 180 + 40
            .andExpect(jsonPath("$.breakdown.discount").value(0.0))
            .andExpect(jsonPath("$.breakdown.discountedSubtotal").value(400.0))
            .andExpect(jsonPath("$.breakdown.deliveryFee").value(30.0))
            .andExpect(jsonPath("$.breakdown.deliveryDiscount").value(0.0))
            .andExpect(jsonPath("$.breakdown.deliveryCharged").value(30.0))
            .andExpect(jsonPath("$.breakdown.taxableAmount").value(430.0))
            .andExpect(jsonPath("$.breakdown.gstRate").value(0.05))
            .andExpect(jsonPath("$.breakdown.gstAmount").value(21.5))        // 430 x 5%
            .andExpect(jsonPath("$.breakdown.total").value(451.5))
            .andExpect(jsonPath("$.breakdown.couponCode").doesNotExist())
            .andExpect(jsonPath("$.delivery").doesNotExist())
            .andExpect(jsonPath("$.notes").value("Ring the bell"))
            .andExpect(jsonPath("$.deliveryAddress").value("4 FC Road, Pune 411004"))
            .andExpect(jsonPath("$.items", hasSize(2)))
            .andExpect(jsonPath("$.items[?(@.name=='Paneer Tikka')].unitPrice", contains(180.0)))
            .andExpect(jsonPath("$.items[?(@.name=='Paneer Tikka')].lineTotal", contains(360.0)))
            .andExpect(jsonPath("$.history", hasSize(1)))
            .andExpect(jsonPath("$.history[0].from").doesNotExist())
            .andExpect(jsonPath("$.history[0].to").value("PLACED"))
            .andExpect(jsonPath("$.history[0].changedByRole").value("CUSTOMER"));
    }

    @Test
    void checkoutEmptiesTheCartAndCreatesAPendingPayment() throws Exception {
        long orderId = placeOrder();

        doGet("/api/cart", customer).andExpect(jsonPath("$.items", hasSize(0))).andExpect(jsonPath("$.restaurantId").doesNotExist());
        Optional<Payment> payments = paymentRepository.findByOrderId(orderId);
        org.assertj.core.api.Assertions.assertThat(payments).get().satisfies(payment -> {
            org.assertj.core.api.Assertions.assertThat(payment.getAmount()).isEqualByComparingTo("451.50");
            org.assertj.core.api.Assertions.assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        });
    }

    @Test
    void amountsSentByTheClientAreIgnored() throws Exception {
        addToCart(customer, paneer, 1);

        doPost(ORDERS, customer, "{\"addressId\":" + address.getId() + ",\"paymentMethod\":\"CARD\","
            + "\"totalAmount\":0.01,\"subtotal\":0.01,\"deliveryFee\":0,\"unitPrice\":1}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.breakdown.subtotal").value(180.0))
            .andExpect(jsonPath("$.breakdown.total").value(220.5));   // (180 + 30) x 1.05
    }

    @Test
    void theOrderKeepsItsPricesWhenTheMenuChangesLater() throws Exception {
        long orderId = placeOrder();

        paneer.setPrice(new BigDecimal("999.00"));
        paneer.setName("Renamed Dish");
        menuItemRepository.saveAndFlush(paneer);

        doGet(ORDERS + "/" + orderId, customer)
            .andExpect(jsonPath("$.breakdown.total").value(451.5))
            .andExpect(jsonPath("$.items[?(@.name=='Paneer Tikka')].unitPrice", contains(180.0)));
    }

    @Test
    void checkoutUsesTodaysMenuPriceNotThePriceWhenAddedToTheCart() throws Exception {
        addToCart(customer, paneer, 1);
        paneer.setPrice(new BigDecimal("200.00"));
        menuItemRepository.saveAndFlush(paneer);

        doPost(ORDERS, customer, checkoutBody())
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.breakdown.subtotal").value(200.0));
    }

    @Test
    void secondCheckoutOfTheSameCartIs409BecauseTheCartIsNowEmpty() throws Exception {
        placeOrder();

        doPost(ORDERS, customer, checkoutBody())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("Your cart is empty"));
        doGet(ORDERS, customer).andExpect(jsonPath("$.totalElements").value(1)); // still just one order
    }

    @Test
    void emptyCartIs409() throws Exception {
        doPost(ORDERS, customer, checkoutBody()).andExpect(status().isConflict());
    }

    @Test
    void unavailableItemBlocksCheckoutAndLeavesTheCartAlone() throws Exception {
        addToCart(customer, paneer, 1);
        addToCart(customer, naan, 1);
        naan.setAvailable(false);
        menuItemRepository.saveAndFlush(naan);

        doPost(ORDERS, customer, checkoutBody())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("Naan")));

        doGet("/api/cart", customer).andExpect(jsonPath("$.items", hasSize(2)));
        doGet(ORDERS, customer).andExpect(jsonPath("$.content", empty()));
    }

    @Test
    void closedRestaurantBlocksCheckout() throws Exception {
        addToCart(customer, paneer, 1);
        restaurant.setOpen(false);
        restaurantRepository.saveAndFlush(restaurant);

        doPost(ORDERS, customer, checkoutBody())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("closed")));
    }

    @Test
    void belowTheRestaurantMinimumIs409AndTheCartIsKept() throws Exception {
        addToCart(customer, naan, 1); // 40 < minimum 100

        doPost(ORDERS, customer, checkoutBody())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("minimum order")));
        doGet("/api/cart", customer).andExpect(jsonPath("$.items", hasSize(1)));
    }

    @Test
    void someoneElsesAddressIs404() throws Exception {
        addToCart(customer, paneer, 1);
        Address theirs = createAddress(createUser("other@example.com", Role.CUSTOMER));

        doPost(ORDERS, customer, "{\"addressId\":" + theirs.getId() + ",\"paymentMethod\":\"UPI\"}")
            .andExpect(status().isNotFound());
        doGet("/api/cart", customer).andExpect(jsonPath("$.items", hasSize(1)));
    }

    @Test
    void checkoutInputIsValidated() throws Exception {
        doPost(ORDERS, customer, "{}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details", hasItem("addressId: must not be null")))
            .andExpect(jsonPath("$.details", hasItem("paymentMethod: must not be null")));
        doPost(ORDERS, customer, "{\"addressId\":1,\"paymentMethod\":\"BITCOIN\"}").andExpect(status().isBadRequest());
        doPost(ORDERS, customer, "{\"addressId\":1,\"paymentMethod\":\"UPI\",\"notes\":\"" + "x".repeat(256) + "\"}")
            .andExpect(status().isBadRequest());
    }

    // ---- reading orders ----

    @Test
    void listShowsOnlyMyOrdersNewestFirstWithPaging() throws Exception {
        Order first = createOrder(customer, restaurant, OrderStatus.DELIVERED);
        Order second = createOrder(customer, restaurant, OrderStatus.PLACED);
        createOrder(createUser("other@example.com", Role.CUSTOMER), restaurant, OrderStatus.PLACED);

        doGet(ORDERS, customer)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(2))
            .andExpect(jsonPath("$.content[0].id").value(second.getId()))
            .andExpect(jsonPath("$.content[1].id").value(first.getId()));
        doGet(ORDERS + "?size=1&page=1", customer)
            .andExpect(jsonPath("$.content", hasSize(1)))
            .andExpect(jsonPath("$.content[0].id").value(first.getId()))
            .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void badPagingIs400() throws Exception {
        doGet(ORDERS + "?size=0", customer).andExpect(status().isBadRequest());
        doGet(ORDERS + "?size=51", customer).andExpect(status().isBadRequest());
        doGet(ORDERS + "?page=-1", customer).andExpect(status().isBadRequest());
    }

    @Test
    void anotherCustomersOrderIs404() throws Exception {
        Order theirs = createOrder(createUser("other@example.com", Role.CUSTOMER), restaurant, OrderStatus.PLACED);

        doGet(ORDERS + "/" + theirs.getId(), customer).andExpect(status().isNotFound());
        doPost(ORDERS + "/" + theirs.getId() + "/cancel", customer, "{}").andExpect(status().isNotFound());
        doGet(ORDERS + "/999999", customer).andExpect(status().isNotFound());
        doGet(ORDERS + "/abc", customer).andExpect(status().isBadRequest());
    }

    // ---- cancelling: allowed only before PREPARING ----

    @Test
    void customerCanCancelWhilePlacedAndItIsRecorded() throws Exception {
        long orderId = placeOrder();

        doPost(ORDERS + "/" + orderId + "/cancel", customer, "{\"reason\":\"changed my mind\"}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"))
            .andExpect(jsonPath("$.history", hasSize(2)))
            .andExpect(jsonPath("$.history[1].from").value("PLACED"))
            .andExpect(jsonPath("$.history[1].to").value("CANCELLED"))
            .andExpect(jsonPath("$.history[1].changedByRole").value("CUSTOMER"))
            .andExpect(jsonPath("$.history[1].note").value("changed my mind"));
    }

    @Test
    void customerCanCancelWithoutAnyBody() throws Exception {
        long orderId = placeOrder();

        doPost(ORDERS + "/" + orderId + "/cancel", customer, "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.history[1].note").value("Cancelled by customer"));
    }

    @Test
    void customerCanStillCancelAfterTheRestaurantAccepted() throws Exception {
        Order order = createOrder(customer, restaurant, OrderStatus.ACCEPTED);

        doPost(ORDERS + "/" + order.getId() + "/cancel", customer, "{}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void customerCannotCancelOncePreparingOrLater() throws Exception {
        for (OrderStatus tooLate : List.of(OrderStatus.PREPARING, OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERED, OrderStatus.CANCELLED)) {
            Order order = createOrder(customer, restaurant, tooLate);

            doPost(ORDERS + "/" + order.getId() + "/cancel", customer, "{}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_TRANSITION"))
                .andExpect(jsonPath("$.message", containsString("Cannot cancel an order that is " + tooLate)));

            org.assertj.core.api.Assertions.assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus())
                .as("status after refused cancel of %s", tooLate).isEqualTo(tooLate);
            org.assertj.core.api.Assertions.assertThat(orderStatusHistoryRepository.findByOrderIdOrderByCreatedAtAscIdAsc(order.getId()))
                .as("no history written for a refused change").isEmpty();
        }
    }

    @Test
    void cancellingTwiceIs409() throws Exception {
        long orderId = placeOrder();
        doPost(ORDERS + "/" + orderId + "/cancel", customer, "{}").andExpect(status().isOk());

        doPost(ORDERS + "/" + orderId + "/cancel", customer, "{}")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("finished")));
    }

    // ---- coupons at checkout ----

    @Autowired CouponRedemptionRepository couponRedemptionRepository;

    /**
     * The whole test is one transaction, but in real life every request saves its changes and the next one starts with nothing loaded.
     * This does the same between two requests. Without it Hibernate does not yet know every cart line when checkout empties the cart,
     * so one is left behind and ordering again fails.
     */
    private void startFreshRequest() {
        entityManager.flush();
        entityManager.clear();
    }

    /** Fills the cart with 2 x Paneer (360) + 1 x Naan (40) = 400.00 and checks out, optionally with a coupon. */
    private ResultActions checkoutAs(User user, Address addressOfUser, String couponCode) throws Exception {
        startFreshRequest();
        addToCart(user, paneer, 2);
        addToCart(user, naan, 1);
        startFreshRequest();
        String coupon = couponCode == null ? "" : ",\"couponCode\":\"" + couponCode + "\"";
        return doPost(ORDERS, user, "{\"addressId\":" + addressOfUser.getId() + ",\"paymentMethod\":\"UPI\"" + coupon + "}");
    }

    @Test
    void percentageCouponDiscountsTheFoodAndTheBillShowsEveryLine() throws Exception {
        Coupon coupon = createCoupon("SAVE10", DiscountType.PERCENTAGE, "10");

        checkoutAs(customer, address, "SAVE10")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.breakdown.couponCode").value("SAVE10"))
            .andExpect(jsonPath("$.breakdown.subtotal").value(400.0))
            .andExpect(jsonPath("$.breakdown.discount").value(40.0))
            .andExpect(jsonPath("$.breakdown.discountedSubtotal").value(360.0))
            .andExpect(jsonPath("$.breakdown.deliveryFee").value(30.0))
            .andExpect(jsonPath("$.breakdown.taxableAmount").value(390.0))
            .andExpect(jsonPath("$.breakdown.gstAmount").value(19.5))
            .andExpect(jsonPath("$.breakdown.total").value(409.5));

        org.assertj.core.api.Assertions.assertThat(couponRedemptionRepository.countUses(coupon.getId(), OrderStatus.CANCELLED)).isEqualTo(1);
    }

    @Test
    void codeIsCaseInsensitiveAndTrimmed() throws Exception {
        createCoupon("SAVE10", DiscountType.PERCENTAGE, "10");

        checkoutAs(customer, address, "  save10 ")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.breakdown.couponCode").value("SAVE10"));
    }

    @Test
    void flatCouponTakesAFixedAmountOffTheFood() throws Exception {
        createCoupon("FLAT50", DiscountType.FLAT, "50");

        checkoutAs(customer, address, "FLAT50")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.breakdown.discount").value(50.0))
            .andExpect(jsonPath("$.breakdown.taxableAmount").value(380.0))   // 350 + 30
            .andExpect(jsonPath("$.breakdown.gstAmount").value(19.0))
            .andExpect(jsonPath("$.breakdown.total").value(399.0));
    }

    @Test
    void freeDeliveryCouponWaivesTheFeeAndKeepsItVisibleOnTheBill() throws Exception {
        createCoupon("SHIPFREE", DiscountType.FREE_DELIVERY, "0");

        checkoutAs(customer, address, "SHIPFREE")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.breakdown.discount").value(0.0))
            .andExpect(jsonPath("$.breakdown.deliveryFee").value(30.0))
            .andExpect(jsonPath("$.breakdown.deliveryDiscount").value(30.0))
            .andExpect(jsonPath("$.breakdown.deliveryCharged").value(0.0))
            .andExpect(jsonPath("$.breakdown.taxableAmount").value(400.0))
            .andExpect(jsonPath("$.breakdown.gstAmount").value(20.0))
            .andExpect(jsonPath("$.breakdown.total").value(420.0));
    }

    @Test
    void percentageCouponRespectsItsMaxDiscount() throws Exception {
        Coupon half = createCoupon("HALF", DiscountType.PERCENTAGE, "50");
        half.setMaxDiscount(new BigDecimal("100.00"));
        couponRepository.saveAndFlush(half);

        checkoutAs(customer, address, "HALF")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.breakdown.discount").value(100.0))        // 50% would be 200.00
            .andExpect(jsonPath("$.breakdown.taxableAmount").value(330.0))   // 300 + 30
            .andExpect(jsonPath("$.breakdown.gstAmount").value(16.5))
            .andExpect(jsonPath("$.breakdown.total").value(346.5));
    }

    @Test
    void theCouponOnTheOrderIsStillShownWhenTheOrderIsReadLater() throws Exception {
        createCoupon("SAVE10", DiscountType.PERCENTAGE, "10");
        String order = checkoutAs(customer, address, "SAVE10").andReturn().getResponse().getContentAsString();
        long orderId = ((Number) JsonPath.read(order, "$.id")).longValue();

        doGet(ORDERS + "/" + orderId, customer)
            .andExpect(jsonPath("$.breakdown.couponCode").value("SAVE10"))
            .andExpect(jsonPath("$.breakdown.total").value(409.5));
    }

    @Test
    void unknownCouponIs409WithACodeAndTheCartAndOrdersAreUntouched() throws Exception {
        checkoutAs(customer, address, "NOSUCH")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVALID_COUPON"))
            .andExpect(jsonPath("$.message").value("This coupon code does not exist"));

        doGet("/api/cart", customer).andExpect(jsonPath("$.items", hasSize(2)));
        doGet(ORDERS, customer).andExpect(jsonPath("$.content", empty()));
    }

    @Test
    void expiredAndNotYetValidAndSwitchedOffCouponsAreRefused() throws Exception {
        couponRepository.save(new Coupon("EXPIRED", DiscountType.FLAT, new BigDecimal("20"),
            LocalDateTime.now().minusDays(10), LocalDateTime.now().minusDays(1)));
        couponRepository.save(new Coupon("FUTURE", DiscountType.FLAT, new BigDecimal("20"),
            LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(10)));
        Coupon off = createCoupon("SWITCHEDOFF", DiscountType.FLAT, "20");
        off.setActive(false);
        couponRepository.saveAndFlush(off);
        addToCart(customer, paneer, 2);
        addToCart(customer, naan, 1);
        String body = "{\"addressId\":" + address.getId() + ",\"paymentMethod\":\"UPI\",\"couponCode\":\"%s\"}";

        doPost(ORDERS, customer, body.formatted("EXPIRED")).andExpect(status().isConflict()).andExpect(jsonPath("$.message", containsString("expired")));
        doPost(ORDERS, customer, body.formatted("FUTURE")).andExpect(status().isConflict()).andExpect(jsonPath("$.message", containsString("not valid yet")));
        doPost(ORDERS, customer, body.formatted("SWITCHEDOFF")).andExpect(status().isConflict()).andExpect(jsonPath("$.message", containsString("no longer active")));
    }

    @Test
    void orderBelowTheCouponMinimumIsRefusedWithTheFigures() throws Exception {
        Coupon big = createCoupon("BIGSPENDER", DiscountType.FLAT, "100");
        big.setMinOrderAmount(new BigDecimal("500.00"));
        couponRepository.saveAndFlush(big);

        checkoutAs(customer, address, "BIGSPENDER")   // food comes to 400.00
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("Coupon BIGSPENDER needs a minimum order of 500.00 (your items come to 400.00)"));
    }

    // ---- usage limits ----

    @Test
    void perCustomerLimitStopsASecondUseButNotAnotherCustomer() throws Exception {
        Coupon once = createCoupon("ONCE", DiscountType.FLAT, "50");
        once.setPerUserLimit(1);
        couponRepository.saveAndFlush(once);
        User other = createUser("other@example.com", Role.CUSTOMER);
        Address otherAddress = createAddress(other);

        checkoutAs(customer, address, "ONCE").andExpect(status().isCreated());
        checkoutAs(customer, address, "ONCE")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("You have already used coupon ONCE"));
        checkoutAs(other, otherAddress, "ONCE").andExpect(status().isCreated()); // someone else's use does not count against me
    }

    @Test
    void cancellingTheOrderGivesTheCouponUseBack() throws Exception {
        Coupon once = createCoupon("ONCE", DiscountType.FLAT, "50");
        once.setPerUserLimit(1);
        couponRepository.saveAndFlush(once);

        String first = checkoutAs(customer, address, "ONCE").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long firstId = ((Number) JsonPath.read(first, "$.id")).longValue();
        doPost(ORDERS + "/" + firstId + "/cancel", customer, "{}").andExpect(status().isOk());

        checkoutAs(customer, address, "ONCE").andExpect(status().isCreated()); // allowed again
    }

    @Test
    void overallLimitMakesTheCouponUsedUpForEveryone() throws Exception {
        Coupon limited = createCoupon("FIRSTONE", DiscountType.FLAT, "50");
        limited.setUsageLimit(1);
        couponRepository.saveAndFlush(limited);
        User other = createUser("other@example.com", Role.CUSTOMER);
        Address otherAddress = createAddress(other);

        checkoutAs(customer, address, "FIRSTONE").andExpect(status().isCreated());
        checkoutAs(other, otherAddress, "FIRSTONE")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("Coupon FIRSTONE has been used up"));
    }

    @Test
    void theLastRemainingUseWorksAndTheNextIsRefused() throws Exception {
        Coupon two = createCoupon("TWICE", DiscountType.FLAT, "10");
        two.setUsageLimit(2);
        couponRepository.saveAndFlush(two);
        User second = createUser("second@example.com", Role.CUSTOMER);
        User third = createUser("third@example.com", Role.CUSTOMER);

        checkoutAs(customer, address, "TWICE").andExpect(status().isCreated());
        checkoutAs(second, createAddress(second), "TWICE").andExpect(status().isCreated());   // the 2nd and last use
        checkoutAs(third, createAddress(third), "TWICE").andExpect(status().isConflict());
    }

    @Test
    void checkoutWithoutACouponIsUnchanged() throws Exception {
        checkoutAs(customer, address, null)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.breakdown.total").value(451.5))
            .andExpect(jsonPath("$.breakdown.couponCode").doesNotExist());
    }

    @Test
    void reasonLongerThan255IsRejected() throws Exception {
        long orderId = placeOrder();

        doPost(ORDERS + "/" + orderId + "/cancel", customer, "{\"reason\":\"" + "x".repeat(256) + "\"}")
            .andExpect(status().isBadRequest());
    }

    // ---- the live map ----

    @Test
    void theMapShowsTheRestaurantAndTheAddressTheOrderGoesTo() throws Exception {
        restaurant.setLatitude(new BigDecimal("18.516700"));
        restaurant.setLongitude(new BigDecimal("73.878600"));
        address.setLatitude(new BigDecimal("18.528600"));
        address.setLongitude(new BigDecimal("73.874800"));
        Order order = createOrder(customer, restaurant, OrderStatus.OUT_FOR_DELIVERY);
        order.setDeliveryAddress(address);

        doGet(ORDERS + "/" + order.getId() + "/tracking", customer)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.restaurant.latitude").value(18.5167))
            .andExpect(jsonPath("$.destination.longitude").value(73.8748))
            .andExpect(jsonPath("$.rider").isEmpty());
    }

    @Test
    void theMapIsOnlyForTheCustomerOfTheOrder() throws Exception {
        String url = ORDERS + "/" + createOrder(customer, restaurant, OrderStatus.OUT_FOR_DELIVERY).getId() + "/tracking";

        doGet(url, null).andExpect(status().isUnauthorized());
        doGet(url, owner).andExpect(status().isForbidden());
        doGet(url, createUser("other@example.com", Role.CUSTOMER)).andExpect(status().isNotFound());
    }
}
