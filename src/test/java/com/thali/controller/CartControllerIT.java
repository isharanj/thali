package com.thali.controller;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thali.model.ApprovalStatus;
import com.thali.model.MenuItem;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.support.AbstractApiIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.transaction.annotation.Transactional;

@AutoConfigureMockMvc
@Transactional
class CartControllerIT extends AbstractApiIT {

    private static final String CART = "/api/cart";

    private User customer;
    private Restaurant spiceHub;
    private Restaurant dosaCorner;
    private MenuItem paneer;
    private MenuItem naan;
    private MenuItem dosa;

    @BeforeEach
    void setUp() {
        customer = createUser("customer@example.com", Role.CUSTOMER);
        User owner = createUser("owner@example.com", Role.RESTAURANT_OWNER);

        spiceHub = createRestaurant(owner, "Spice Hub", "Pune", ApprovalStatus.APPROVED);
        var spiceMenu = createCategory(spiceHub, "Mains");
        paneer = createItem(spiceMenu, "Paneer Tikka", "180.00", true, true);
        naan = createItem(spiceMenu, "Naan", "40.00", true, true);

        dosaCorner = createRestaurant(owner, "Dosa Corner", "Pune", ApprovalStatus.APPROVED);
        dosa = createItem(createCategory(dosaCorner, "Tiffin"), "Masala Dosa", "80.00", true, true);
    }

    private static String add(MenuItem item, int quantity) {
        return "{\"menuItemId\":" + item.getId() + ",\"quantity\":" + quantity + "}";
    }

    private static String addReplacing(MenuItem item, int quantity) {
        return "{\"menuItemId\":" + item.getId() + ",\"quantity\":" + quantity + ",\"replaceCart\":true}";
    }

    // ---- who may use the cart ----

    @Test
    void anonymousIs401() throws Exception {
        doGet(CART, null).andExpect(status().isUnauthorized());
        doPost(CART + "/items", null, add(paneer, 1)).andExpect(status().isUnauthorized());
    }

    @Test
    void onlyCustomersHaveACart() throws Exception {
        doGet(CART, restaurantOwner()).andExpect(status().isForbidden());
        doGet(CART, createUser("rider@example.com", Role.DELIVERY_PARTNER)).andExpect(status().isForbidden());
        doPost(CART + "/items", createUser("admin@example.com", Role.ADMIN), add(paneer, 1)).andExpect(status().isForbidden());
    }

    private User restaurantOwner() {
        return spiceHub.getOwner();
    }

    // ---- basic cart ----

    @Test
    void newCustomerHasAnEmptyCart() throws Exception {
        doGet(CART, customer)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items", hasSize(0)))
            .andExpect(jsonPath("$.itemCount").value(0))
            .andExpect(jsonPath("$.subtotal").value(0));
    }

    @Test
    void addingItemsBuildsTheCartWithTotals() throws Exception {
        doPost(CART + "/items", customer, add(paneer, 2)).andExpect(status().isOk());
        doPost(CART + "/items", customer, add(naan, 3)).andExpect(status().isOk());

        doGet(CART, customer)
            .andExpect(jsonPath("$.restaurantName").value("Spice Hub"))
            .andExpect(jsonPath("$.items", hasSize(2)))
            .andExpect(jsonPath("$.itemCount").value(5))
            .andExpect(jsonPath("$.subtotal").value(480.0)); // 2 x 180 + 3 x 40
    }

    @Test
    void addingTheSameItemTwiceRaisesTheQuantity() throws Exception {
        doPost(CART + "/items", customer, add(paneer, 1)).andExpect(status().isOk());
        doPost(CART + "/items", customer, add(paneer, 2))
            .andExpect(jsonPath("$.items", hasSize(1)))
            .andExpect(jsonPath("$.items[0].quantity").value(3))
            .andExpect(jsonPath("$.items[0].lineTotal").value(540.0));
    }

    @Test
    void cartsAreSeparatePerCustomer() throws Exception {
        doPost(CART + "/items", customer, add(paneer, 1)).andExpect(status().isOk());
        User other = createUser("other@example.com", Role.CUSTOMER);

        doGet(CART, other).andExpect(jsonPath("$.items", hasSize(0)));
        doPost(CART + "/items", other, add(dosa, 1)).andExpect(status().isOk()); // a different restaurant is fine for a different customer
        doGet(CART, customer).andExpect(jsonPath("$.restaurantName").value("Spice Hub"));
    }

    // ---- one restaurant at a time ----

    @Test
    void itemFromAnotherRestaurantIsRefusedWith409AndAMachineReadableCode() throws Exception {
        doPost(CART + "/items", customer, add(paneer, 2)).andExpect(status().isOk());

        doPost(CART + "/items", customer, add(dosa, 1))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CART_RESTAURANT_CONFLICT"))
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Spice Hub")));

        doGet(CART, customer) // nothing changed
            .andExpect(jsonPath("$.restaurantName").value("Spice Hub"))
            .andExpect(jsonPath("$.items", hasSize(1)))
            .andExpect(jsonPath("$.items[0].name").value("Paneer Tikka"));
    }

    @Test
    void confirmingTheSwitchReplacesTheCart() throws Exception {
        doPost(CART + "/items", customer, add(paneer, 2)).andExpect(status().isOk());
        doPost(CART + "/items", customer, add(naan, 1)).andExpect(status().isOk());

        doPost(CART + "/items", customer, addReplacing(dosa, 1))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.restaurantName").value("Dosa Corner"))
            .andExpect(jsonPath("$.items", hasSize(1)))
            .andExpect(jsonPath("$.subtotal").value(80.0));

        doGet(CART, customer) // the change was saved
            .andExpect(jsonPath("$.restaurantName").value("Dosa Corner"))
            .andExpect(jsonPath("$.items", hasSize(1)));
    }

    @Test
    void afterClearingTheCartAnyRestaurantIsAllowedAgain() throws Exception {
        doPost(CART + "/items", customer, add(paneer, 1)).andExpect(status().isOk());

        doDelete(CART, customer).andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(0)));
        doPost(CART + "/items", customer, add(dosa, 1)).andExpect(status().isOk());
    }

    @Test
    void afterRemovingTheLastItemAnyRestaurantIsAllowedAgain() throws Exception {
        doPost(CART + "/items", customer, add(paneer, 1)).andExpect(status().isOk());

        doDelete(CART + "/items/" + paneer.getId(), customer).andExpect(jsonPath("$.items", hasSize(0)));
        doPost(CART + "/items", customer, add(dosa, 1)).andExpect(status().isOk());
    }

    // ---- items that can't be ordered ----

    @Test
    void unavailableItemIs409() throws Exception {
        MenuItem soldOut = createItem(naan.getCategory(), "Sold Out Curry", "99.00", true, false);

        doPost(CART + "/items", customer, add(soldOut, 1))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("unavailable")));
    }

    @Test
    void closedRestaurantIs409() throws Exception {
        spiceHub.setOpen(false);
        restaurantRepository.saveAndFlush(spiceHub);

        doPost(CART + "/items", customer, add(paneer, 1))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("closed")));
    }

    @Test
    void itemOfAnUnapprovedRestaurantIs404() throws Exception {
        Restaurant pending = createRestaurant(spiceHub.getOwner(), "Pending Place", "Pune", ApprovalStatus.PENDING);
        MenuItem hidden = createItem(createCategory(pending, "Mains"), "Hidden Dish", "50.00", true, true);

        doPost(CART + "/items", customer, add(hidden, 1)).andExpect(status().isNotFound());
    }

    @Test
    void unknownItemIs404() throws Exception {
        doPost(CART + "/items", customer, "{\"menuItemId\":999999,\"quantity\":1}").andExpect(status().isNotFound());
    }

    @Test
    void itemSwitchedOffAfterBeingAddedIsFlaggedInTheCart() throws Exception {
        doPost(CART + "/items", customer, add(paneer, 1)).andExpect(status().isOk());
        paneer.setAvailable(false);
        menuItemRepository.saveAndFlush(paneer);

        doGet(CART, customer).andExpect(jsonPath("$.items[0].available").value(false));
    }

    // ---- quote: the itemized bill before ordering ----

    @Test
    void quoteShowsTheItemizedBillWithoutSavingAnything() throws Exception {
        spiceHub.setDeliveryFee(new java.math.BigDecimal("30.00"));
        restaurantRepository.saveAndFlush(spiceHub);
        doPost(CART + "/items", customer, add(paneer, 2)).andExpect(status().isOk());
        doPost(CART + "/items", customer, add(naan, 3)).andExpect(status().isOk());

        doGet(CART + "/quote", customer)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.restaurantName").value("Spice Hub"))
            .andExpect(jsonPath("$.items", hasSize(2)))
            .andExpect(jsonPath("$.breakdown.subtotal").value(480.0))        // 2 x 180 + 3 x 40
            .andExpect(jsonPath("$.breakdown.discount").value(0.0))
            .andExpect(jsonPath("$.breakdown.deliveryFee").value(30.0))
            .andExpect(jsonPath("$.breakdown.taxableAmount").value(510.0))
            .andExpect(jsonPath("$.breakdown.gstRate").value(0.05))
            .andExpect(jsonPath("$.breakdown.gstAmount").value(25.5))        // 510 x 5%
            .andExpect(jsonPath("$.breakdown.total").value(535.5))
            .andExpect(jsonPath("$.breakdown.couponCode").doesNotExist());

        doGet("/api/orders", customer).andExpect(jsonPath("$.totalElements").value(0)); // nothing was ordered
        doGet(CART, customer).andExpect(jsonPath("$.items", hasSize(2)));               // the cart is untouched
    }

    @Test
    void quoteWithACouponShowsItsEffect() throws Exception {
        createCoupon("SAVE10", com.thali.model.DiscountType.PERCENTAGE, "10");
        doPost(CART + "/items", customer, add(paneer, 2)).andExpect(status().isOk());
        doPost(CART + "/items", customer, add(naan, 3)).andExpect(status().isOk());

        doGet(CART + "/quote?couponCode=save10", customer)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.breakdown.couponCode").value("SAVE10"))
            .andExpect(jsonPath("$.breakdown.discount").value(48.0))               // 10% of 480.00
            .andExpect(jsonPath("$.breakdown.discountedSubtotal").value(432.0))
            .andExpect(jsonPath("$.breakdown.gstAmount").value(21.6))              // 432 x 5%
            .andExpect(jsonPath("$.breakdown.total").value(453.6));
    }

    @Test
    void quoteWithABadCouponExplainsWhy() throws Exception {
        doPost(CART + "/items", customer, add(naan, 1)).andExpect(status().isOk());

        doGet(CART + "/quote?couponCode=NOSUCH", customer)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVALID_COUPON"))
            .andExpect(jsonPath("$.message").value("This coupon code does not exist"));
    }

    @Test
    void quoteOfAnEmptyCartIs409() throws Exception {
        doGet(CART + "/quote", customer)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("Your cart is empty"));
    }

    @Test
    void quoteIsForCustomersOnly() throws Exception {
        doGet(CART + "/quote", null).andExpect(status().isUnauthorized());
        doGet(CART + "/quote", restaurantOwner()).andExpect(status().isForbidden());
        doGet(CART + "/quote?couponCode=" + "x".repeat(41), customer).andExpect(status().isBadRequest());
    }

    // ---- validation ----

    @Test
    void quantityMustBeBetween1And50() throws Exception {
        doPost(CART + "/items", customer, add(paneer, 0))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details", hasItem("quantity: must be greater than or equal to 1")));
        doPost(CART + "/items", customer, add(paneer, 51)).andExpect(status().isBadRequest());
        doPost(CART + "/items", customer, add(paneer, -3)).andExpect(status().isBadRequest());
    }

    @Test
    void missingFieldsAre400() throws Exception {
        doPost(CART + "/items", customer, "{}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details", hasItem("menuItemId: must not be null")))
            .andExpect(jsonPath("$.details", hasItem("quantity: must not be null")));
    }

    @Test
    void totalOfOneItemCannotExceed50() throws Exception {
        doPost(CART + "/items", customer, add(paneer, 40)).andExpect(status().isOk());

        doPost(CART + "/items", customer, add(paneer, 11)).andExpect(status().isConflict());
        doGet(CART, customer).andExpect(jsonPath("$.items[0].quantity").value(40));
    }

    // ---- updating and removing ----

    @Test
    void updateSetsTheQuantity() throws Exception {
        doPost(CART + "/items", customer, add(paneer, 1)).andExpect(status().isOk());

        doPut(CART + "/items/" + paneer.getId(), customer, "{\"quantity\":4}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].quantity").value(4))
            .andExpect(jsonPath("$.subtotal").value(720.0));
    }

    @Test
    void updateValidatesQuantityAndRequiresTheItemToBeInTheCart() throws Exception {
        doPost(CART + "/items", customer, add(paneer, 1)).andExpect(status().isOk());

        doPut(CART + "/items/" + paneer.getId(), customer, "{\"quantity\":0}").andExpect(status().isBadRequest());
        doPut(CART + "/items/" + naan.getId(), customer, "{\"quantity\":2}").andExpect(status().isNotFound());
        doPut(CART + "/items/abc", customer, "{\"quantity\":2}").andExpect(status().isBadRequest());
    }

    @Test
    void removeDeletesOneLine() throws Exception {
        doPost(CART + "/items", customer, add(paneer, 1)).andExpect(status().isOk());
        doPost(CART + "/items", customer, add(naan, 1)).andExpect(status().isOk());

        doDelete(CART + "/items/" + paneer.getId(), customer)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items", hasSize(1)))
            .andExpect(jsonPath("$.items[0].name").value("Naan"));
        doDelete(CART + "/items/" + paneer.getId(), customer).andExpect(status().isNotFound()); // already gone
    }

    @Test
    void clearOnAnEmptyCartIsHarmless() throws Exception {
        doDelete(CART, customer).andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(0)));
    }
}
