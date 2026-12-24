package com.thali.controller;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.thali.model.ApprovalStatus;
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
class OwnerRestaurantControllerIT extends AbstractApiIT {

    private static final String BASE = "/api/owner/restaurants";

    private static final String RESTAURANT = """
        {"name":"Spice Hub","description":"North Indian","cuisine":"Indian","addressLine":"12 MG Road",
         "city":"Pune","phone":"+91 20 1234 5678","deliveryFee":30.00,"minOrderAmount":150.00}
        """;

    private User owner;
    private User otherOwner;

    @BeforeEach
    void setUp() {
        owner = createUser("owner@example.com", Role.RESTAURANT_OWNER);
        otherOwner = createUser("other-owner@example.com", Role.RESTAURANT_OWNER);
    }

    private static String itemJson(Number categoryId, String price) {
        return """
            {"categoryId":%s,"name":"Paneer Tikka","description":"Grilled","price":%s,"vegetarian":true}
            """.formatted(categoryId, price);
    }

    private long createCategory(User user, long restaurantId, String name) throws Exception {
        String body = doPost(BASE + "/" + restaurantId + "/categories", user, "{\"name\":\"" + name + "\",\"sortOrder\":1}")
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    // ---- who may call these endpoints ----

    @Test
    void anonymousIs401() throws Exception {
        doGet(BASE, null).andExpect(status().isUnauthorized());
        doPost(BASE, null, RESTAURANT).andExpect(status().isUnauthorized());
    }

    @Test
    void customerCannotUseOwnerEndpoints() throws Exception {
        User customer = createUser("customer@example.com", Role.CUSTOMER);

        doPost(BASE, customer, RESTAURANT)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.status").value(403));
        doGet(BASE, customer).andExpect(status().isForbidden());
    }

    @Test
    void deliveryPartnerAndAdminCannotUseOwnerEndpoints() throws Exception {
        doPost(BASE, createUser("rider@example.com", Role.DELIVERY_PARTNER), RESTAURANT).andExpect(status().isForbidden());
        doPost(BASE, createUser("admin@example.com", Role.ADMIN), RESTAURANT).andExpect(status().isForbidden());
    }

    // ---- restaurants ----

    @Test
    void createStartsPendingAndBelongsToCaller() throws Exception {
        doPost(BASE, owner, RESTAURANT)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value("Spice Hub"))
            .andExpect(jsonPath("$.approvalStatus").value("PENDING"))
            .andExpect(jsonPath("$.open").value(true))
            .andExpect(jsonPath("$.deliveryFee").value(30.0));

        doGet(BASE, owner).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void createValidatesInput() throws Exception {
        doPost(BASE, owner, """
            {"name":"","addressLine":"12 MG Road","city":"Pune","deliveryFee":-5,"minOrderAmount":10.123}
            """)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details", hasItem("name: must not be blank")))
            .andExpect(jsonPath("$.details", hasItem("deliveryFee: must be greater than or equal to 0")));
    }

    @Test
    void createRequiresMoneyFields() throws Exception {
        doPost(BASE, owner, """
            {"name":"Spice Hub","addressLine":"12 MG Road","city":"Pune"}
            """)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details", hasItem("deliveryFee: must not be null")));
    }

    @Test
    void listShowsOnlyOwnRestaurants() throws Exception {
        createRestaurant(owner, "Mine", "Pune", ApprovalStatus.APPROVED);
        createRestaurant(otherOwner, "Not mine", "Pune", ApprovalStatus.APPROVED);

        doGet(BASE, owner)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].name").value("Mine"));
    }

    @Test
    void updateOwnRestaurant() throws Exception {
        Restaurant mine = createRestaurant(owner, "Old Name", "Pune", ApprovalStatus.APPROVED);

        doPut(BASE + "/" + mine.getId(), owner, RESTAURANT.replace("}", ",\"open\":false}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("Spice Hub"))
            .andExpect(jsonPath("$.open").value(false))
            .andExpect(jsonPath("$.approvalStatus").value("APPROVED"));
    }

    @Test
    void ownerCannotUpdateAnotherOwnersRestaurant() throws Exception {
        Restaurant theirs = createRestaurant(otherOwner, "Theirs", "Pune", ApprovalStatus.APPROVED);

        doPut(BASE + "/" + theirs.getId(), owner, RESTAURANT).andExpect(status().isNotFound());

        doGet(BASE, otherOwner).andExpect(jsonPath("$[0].name").value("Theirs")); // unchanged
    }

    @Test
    void nonNumericIdIs400() throws Exception {
        doPut(BASE + "/abc", owner, RESTAURANT).andExpect(status().isBadRequest());
    }

    // ---- menu categories ----

    @Test
    void createCategoryInOwnRestaurant() throws Exception {
        Restaurant mine = createRestaurant(owner, "Mine", "Pune", ApprovalStatus.PENDING);

        doPost(BASE + "/" + mine.getId() + "/categories", owner, "{\"name\":\"Mains\",\"sortOrder\":2}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value("Mains"))
            .andExpect(jsonPath("$.sortOrder").value(2))
            .andExpect(jsonPath("$.restaurantId").value(mine.getId()));
    }

    @Test
    void duplicateCategoryNameIs409() throws Exception {
        Restaurant mine = createRestaurant(owner, "Mine", "Pune", ApprovalStatus.PENDING);
        createCategory(owner, mine.getId(), "Mains");

        doPost(BASE + "/" + mine.getId() + "/categories", owner, "{\"name\":\"mains\"}").andExpect(status().isConflict());
    }

    @Test
    void categoryNameIsValidated() throws Exception {
        Restaurant mine = createRestaurant(owner, "Mine", "Pune", ApprovalStatus.PENDING);

        doPost(BASE + "/" + mine.getId() + "/categories", owner, "{\"name\":\" \",\"sortOrder\":-1}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details", hasItem("name: must not be blank")));
    }

    @Test
    void ownerCannotAddCategoryToAnotherOwnersRestaurant() throws Exception {
        Restaurant theirs = createRestaurant(otherOwner, "Theirs", "Pune", ApprovalStatus.APPROVED);

        doPost(BASE + "/" + theirs.getId() + "/categories", owner, "{\"name\":\"Sneaky\"}").andExpect(status().isNotFound());
    }

    // ---- menu items ----

    @Test
    void createItemInOwnRestaurant() throws Exception {
        Restaurant mine = createRestaurant(owner, "Mine", "Pune", ApprovalStatus.PENDING);
        long categoryId = createCategory(owner, mine.getId(), "Starters");

        doPost(BASE + "/" + mine.getId() + "/menu-items", owner, itemJson(categoryId, "180.50"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value("Paneer Tikka"))
            .andExpect(jsonPath("$.price").value(180.5))
            .andExpect(jsonPath("$.available").value(true))
            .andExpect(jsonPath("$.vegetarian").value(true))
            .andExpect(jsonPath("$.categoryId").value(categoryId));
    }

    @Test
    void itemPriceIsValidated() throws Exception {
        Restaurant mine = createRestaurant(owner, "Mine", "Pune", ApprovalStatus.PENDING);
        long categoryId = createCategory(owner, mine.getId(), "Starters");

        doPost(BASE + "/" + mine.getId() + "/menu-items", owner, itemJson(categoryId, "-1"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details", hasItem("price: must be greater than or equal to 0.00")));
        doPost(BASE + "/" + mine.getId() + "/menu-items", owner, itemJson(categoryId, "10.999"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void itemCannotUseACategoryFromAnotherRestaurant() throws Exception {
        Restaurant mine = createRestaurant(owner, "Mine", "Pune", ApprovalStatus.PENDING);
        Restaurant theirs = createRestaurant(otherOwner, "Theirs", "Pune", ApprovalStatus.PENDING);
        long theirCategory = createCategory(otherOwner, theirs.getId(), "Theirs Only");

        doPost(BASE + "/" + mine.getId() + "/menu-items", owner, itemJson(theirCategory, "50"))
            .andExpect(status().isNotFound());
    }

    @Test
    void ownerCannotAddItemToAnotherOwnersRestaurant() throws Exception {
        Restaurant theirs = createRestaurant(otherOwner, "Theirs", "Pune", ApprovalStatus.PENDING);
        long theirCategory = createCategory(otherOwner, theirs.getId(), "Mains");

        doPost(BASE + "/" + theirs.getId() + "/menu-items", owner, itemJson(theirCategory, "50"))
            .andExpect(status().isNotFound());
    }

    @Test
    void updateItemChangesPriceAndAvailability() throws Exception {
        Restaurant mine = createRestaurant(owner, "Mine", "Pune", ApprovalStatus.PENDING);
        long categoryId = createCategory(owner, mine.getId(), "Starters");
        String created = doPost(BASE + "/" + mine.getId() + "/menu-items", owner, itemJson(categoryId, "100"))
            .andReturn().getResponse().getContentAsString();
        long itemId = ((Number) JsonPath.read(created, "$.id")).longValue();

        doPut(BASE + "/" + mine.getId() + "/menu-items/" + itemId, owner,
            itemJson(categoryId, "120").replace("}", ",\"available\":false}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.price").value(120.0))
            .andExpect(jsonPath("$.available").value(false));
    }

    // ---- availability on/off and the owner's menu view ----

    @Test
    void ownerCanSwitchADishOffAndOnAndCustomersSeeTheChange() throws Exception {
        Restaurant mine = createRestaurant(owner, "Mine", "Pune", ApprovalStatus.APPROVED);
        var category = createCategory(mine, "Mains");
        var dish = createItem(category, "Butter Chicken", "220.00", false, true);
        String menuUrl = "/api/restaurants/" + mine.getId() + "/menu";
        String toggleUrl = BASE + "/" + mine.getId() + "/menu-items/" + dish.getId() + "/availability";

        doPatch(toggleUrl, owner, "{\"available\":false}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.available").value(false))
            .andExpect(jsonPath("$.price").value(220.0)); // nothing else changed
        doGet(menuUrl, null).andExpect(jsonPath("$.categories[0].items", hasSize(0)));          // customers: hidden
        doGet(BASE + "/" + mine.getId() + "/menu", owner)
            .andExpect(jsonPath("$.categories[0].items", hasSize(1)))                           // owner: still listed
            .andExpect(jsonPath("$.categories[0].items[0].available").value(false));

        doPatch(toggleUrl, owner, "{\"available\":true}").andExpect(jsonPath("$.available").value(true));
        doGet(menuUrl, null).andExpect(jsonPath("$.categories[0].items", hasSize(1)));
    }

    @Test
    void availabilityBodyIsValidated() throws Exception {
        Restaurant mine = createRestaurant(owner, "Mine", "Pune", ApprovalStatus.APPROVED);
        var dish = createItem(createCategory(mine, "Mains"), "Dal", "90.00", true, true);

        doPatch(BASE + "/" + mine.getId() + "/menu-items/" + dish.getId() + "/availability", owner, "{}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details", hasItem("available: must not be null")));
    }

    @Test
    void ownerCannotSwitchAnotherOwnersDishOrReadTheirFullMenu() throws Exception {
        Restaurant theirs = createRestaurant(otherOwner, "Theirs", "Pune", ApprovalStatus.APPROVED);
        var dish = createItem(createCategory(theirs, "Mains"), "Their Dal", "90.00", true, true);

        doPatch(BASE + "/" + theirs.getId() + "/menu-items/" + dish.getId() + "/availability", owner, "{\"available\":false}")
            .andExpect(status().isNotFound());
        doGet(BASE + "/" + theirs.getId() + "/menu", owner).andExpect(status().isNotFound());
        // the dish is untouched
        doGet("/api/restaurants/" + theirs.getId() + "/menu", null)
            .andExpect(jsonPath("$.categories[0].items", hasSize(1)));
    }

    @Test
    void customersCannotUseTheAvailabilityOrOwnerMenuEndpoints() throws Exception {
        User customer = createUser("customer@example.com", Role.CUSTOMER);
        Restaurant mine = createRestaurant(owner, "Mine", "Pune", ApprovalStatus.APPROVED);
        var dish = createItem(createCategory(mine, "Mains"), "Dal", "90.00", true, true);

        doPatch(BASE + "/" + mine.getId() + "/menu-items/" + dish.getId() + "/availability", customer, "{\"available\":false}")
            .andExpect(status().isForbidden());
        doGet(BASE + "/" + mine.getId() + "/menu", customer).andExpect(status().isForbidden());
    }

    @Test
    void ownerCannotEditAnotherOwnersMenuItem() throws Exception {
        Restaurant mine = createRestaurant(owner, "Mine", "Pune", ApprovalStatus.PENDING);
        long myCategory = createCategory(owner, mine.getId(), "Mains");
        Restaurant theirs = createRestaurant(otherOwner, "Theirs", "Pune", ApprovalStatus.PENDING);
        long theirCategory = createCategory(otherOwner, theirs.getId(), "Mains");
        String created = doPost(BASE + "/" + theirs.getId() + "/menu-items", otherOwner, itemJson(theirCategory, "100"))
            .andReturn().getResponse().getContentAsString();
        long theirItemId = ((Number) JsonPath.read(created, "$.id")).longValue();

        // Own restaurant id in the URL, someone else's item id: still not found.
        doPut(BASE + "/" + mine.getId() + "/menu-items/" + theirItemId, owner, itemJson(myCategory, "1"))
            .andExpect(status().isNotFound());
        // Their restaurant id in the URL: not found as well.
        doPut(BASE + "/" + theirs.getId() + "/menu-items/" + theirItemId, owner, itemJson(theirCategory, "1"))
            .andExpect(status().isNotFound());
    }
}
