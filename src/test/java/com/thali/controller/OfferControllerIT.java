package com.thali.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thali.model.Address;
import com.thali.model.ApprovalStatus;
import com.thali.model.Coupon;
import com.thali.model.DiscountType;
import com.thali.model.MenuItem;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.support.AbstractApiIT;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.transaction.annotation.Transactional;

@AutoConfigureMockMvc
@Transactional
class OfferControllerIT extends AbstractApiIT {

    private User customer;
    private User owner;
    private MenuItem paneer;

    @BeforeEach
    void setUp() {
        customer = createUser("customer@example.com", Role.CUSTOMER);
        owner = createUser("owner@example.com", Role.RESTAURANT_OWNER);
        Restaurant restaurant = createRestaurant(owner, "Spice Hub", "Pune", ApprovalStatus.APPROVED);
        restaurant.setDeliveryFee(new BigDecimal("30.00"));
        restaurantRepository.save(restaurant);
        paneer = createItem(createCategory(restaurant, "Mains"), "Paneer Tikka", "200.00", true, true);
    }

    private Coupon publicOffer(String code, DiscountType type, String value, String minOrder) {
        Coupon coupon = createCoupon(code, type, value);
        coupon.setMinOrderAmount(new BigDecimal(minOrder));
        coupon.setPublicOffer(true);
        return couponRepository.saveAndFlush(coupon);
    }

    private void addToCart(User user, int quantity) throws Exception {
        doPost("/api/cart/items", user, "{\"menuItemId\":" + paneer.getId() + ",\"quantity\":" + quantity + "}").andExpect(status().isOk());
    }

    @Test
    void anyoneSeesRunningPublicOffersButNeverPrivateOnes() throws Exception {
        publicOffer("FLAT50", DiscountType.FLAT, "50", "300");
        publicOffer("SHIPFREE", DiscountType.FREE_DELIVERY, "0", "100");
        createCoupon("SECRET", DiscountType.FLAT, "500");
        Coupon off = publicOffer("OFF", DiscountType.FLAT, "50", "0");
        off.setActive(false);
        couponRepository.saveAndFlush(off);
        for (int days : new int[] {-5, 5}) { // one already over, one not started
            Coupon other = new Coupon("DAYS" + (days + 5), DiscountType.FLAT, BigDecimal.TEN,
                LocalDateTime.now().plusDays(days), LocalDateTime.now().plusDays(days + 1));
            other.setPublicOffer(true);
            couponRepository.saveAndFlush(other);
        }

        doGet("/api/offers", null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].code", contains("SHIPFREE", "FLAT50"))) // lowest minimum order first
            .andExpect(jsonPath("$[0].usageLimit").doesNotExist());
    }

    @Test
    void aUsedUpOfferDisappearsAndComesBackWhenThatOrderIsCancelled() throws Exception {
        Coupon one = publicOffer("ONLYONE", DiscountType.FLAT, "50", "0");
        one.setUsageLimit(1);
        couponRepository.saveAndFlush(one);
        Address address = createAddress(customer);
        addToCart(customer, 1);
        doPost("/api/orders", customer, "{\"addressId\":" + address.getId() + ",\"paymentMethod\":\"CASH_ON_DELIVERY\",\"couponCode\":\"ONLYONE\"}")
            .andExpect(status().isCreated());

        doGet("/api/offers", null).andExpect(jsonPath("$", empty()));

        long orderId = orderRepository.findByCustomerIdOrderByCreatedAtDesc(customer.getId()).get(0).getId();
        doPost("/api/orders/" + orderId + "/cancel", customer, "{}").andExpect(status().isOk());
        doGet("/api/offers", null).andExpect(jsonPath("$[*].code", contains("ONLYONE")));
    }

    @Test
    void aCartsOffersSayWhatTheySaveExactlyAsTheQuoteDoes() throws Exception {
        publicOffer("FLAT50", DiscountType.FLAT, "50", "300");
        publicOffer("SHIPFREE", DiscountType.FREE_DELIVERY, "0", "100");
        publicOffer("FLAT99", DiscountType.FLAT, "99", "500.00");
        addToCart(customer, 2); // 400.00 food, 451.50 in all

        doGet("/api/cart/offers", customer)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].offer.code", contains("FLAT50", "SHIPFREE", "FLAT99")))
            .andExpect(jsonPath("$[*].usable", contains(true, true, false)))
            .andExpect(jsonPath("$[0].saving").value(52.5))
            .andExpect(jsonPath("$[2].saving").value(nullValue()))
            .andExpect(jsonPath("$[2].reason", containsString("minimum order of 500.00")));
        doGet("/api/cart/quote?couponCode=FLAT50", customer).andExpect(jsonPath("$.breakdown.total").value(399.0)); // 451.50 - 52.50
    }

    @Test
    void cartOffersAreForCustomersOnlyAndEmptyForAnEmptyCart() throws Exception {
        publicOffer("FLAT50", DiscountType.FLAT, "50", "0");

        doGet("/api/cart/offers", null).andExpect(status().isUnauthorized());
        doGet("/api/cart/offers", owner).andExpect(status().isForbidden());
        doGet("/api/cart/offers", customer).andExpect(status().isOk()).andExpect(jsonPath("$", empty()));
    }
}
