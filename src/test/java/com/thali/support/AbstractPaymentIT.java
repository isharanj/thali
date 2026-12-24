package com.thali.support;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.thali.model.Address;
import com.thali.model.ApprovalStatus;
import com.thali.model.MenuItem;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.PaymentWebhookEventRepository;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Shared set-up for the payment tests: a customer with an address, an approved restaurant (delivery fee 30.00,
 * minimum order 100.00) with two dishes, and helpers to place an order that comes to 2 x 180 + 40 = 400.00,
 * plus delivery 30.00 and 5% GST: 451.50 (45150 paise).
 */
public abstract class AbstractPaymentIT extends AbstractApiIT {

    protected static final long TOTAL_IN_PAISE = 45150;

    @Autowired protected PaymentWebhookEventRepository webhookEventRepository;

    protected User customer;
    protected User owner;
    protected Restaurant restaurant;
    protected MenuItem paneer;
    protected MenuItem naan;
    protected Address address;

    @BeforeEach
    void setUpPaymentWorld() {
        customer = createUser("customer@example.com", Role.CUSTOMER);
        owner = createUser("owner@example.com", Role.RESTAURANT_OWNER);
        restaurant = createRestaurant(owner, "Spice Hub", "Pune", ApprovalStatus.APPROVED);
        restaurant.setDeliveryFee(new BigDecimal("30.00"));
        restaurant.setMinOrderAmount(new BigDecimal("100.00"));
        restaurant.setLatitude(new BigDecimal("18.5204"));
        restaurant.setLongitude(new BigDecimal("73.8567"));
        restaurantRepository.save(restaurant);
        var category = createCategory(restaurant, "Mains");
        paneer = createItem(category, "Paneer Tikka", "180.00", true, true);
        naan = createItem(category, "Naan", "40.00", true, true);
        address = createAddress(customer);
    }

    protected void fillCart(User user) throws Exception {
        doPost("/api/cart/items", user, "{\"menuItemId\":" + paneer.getId() + ",\"quantity\":2}").andExpect(status().isOk());
        doPost("/api/cart/items", user, "{\"menuItemId\":" + naan.getId() + ",\"quantity\":1}").andExpect(status().isOk());
    }

    /** Fills the cart and checks out with the given method; returns the order JSON. */
    protected String placeOrderJson(User user, Address addressOfUser, String paymentMethod) throws Exception {
        fillCart(user);
        return doPost("/api/orders", user, "{\"addressId\":" + addressOfUser.getId() + ",\"paymentMethod\":\"" + paymentMethod + "\"}")
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    }

    protected String placeOrderJson(String paymentMethod) throws Exception {
        return placeOrderJson(customer, address, paymentMethod);
    }

    protected static long orderIdOf(String orderJson) {
        return ((Number) JsonPath.read(orderJson, "$.id")).longValue();
    }

    protected static String razorpayOrderIdOf(String orderJson) {
        return JsonPath.read(orderJson, "$.payment.razorpayOrderId");
    }

    protected String ordersPaymentStatus(long orderId) throws Exception {
        String json = doGet("/api/orders/" + orderId, customer).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.payment.status");
    }
}
