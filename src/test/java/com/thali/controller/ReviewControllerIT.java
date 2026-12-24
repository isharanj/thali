package com.thali.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thali.model.ApprovalStatus;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.support.AbstractApiIT;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.transaction.annotation.Transactional;

@AutoConfigureMockMvc
@Transactional
class ReviewControllerIT extends AbstractApiIT {

    @PersistenceContext EntityManager entityManager;

    private User customer;
    private User owner;
    private Restaurant restaurant;
    private Order delivered;

    @BeforeEach
    void setUp() {
        customer = createUser("customer@example.com", Role.CUSTOMER); // full name "Test CUSTOMER"
        owner = createUser("owner@example.com", Role.RESTAURANT_OWNER);
        restaurant = createRestaurant(owner, "Spice Hub", "Pune", ApprovalStatus.APPROVED);
        delivered = createOrder(customer, restaurant, OrderStatus.DELIVERED);
    }

    private static String reviewUrl(Order order) {
        return "/api/orders/" + order.getId() + "/review";
    }

    private String listUrl() {
        return "/api/restaurants/" + restaurant.getId() + "/reviews";
    }

    /** The whole test is one transaction, so forget cached entities to make the next request read the database. */
    private void forgetCachedEntities() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void aReviewShowsUpOnTheRestaurantAndOnTheOrder() throws Exception {
        doPost(reviewUrl(delivered), customer, "{\"rating\":4,\"comment\":\" Hot and fresh \"}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.rating").value(4))
            .andExpect(jsonPath("$.comment").value("Hot and fresh"))
            .andExpect(jsonPath("$.customerName").value("Test C."));
        Order second = createOrder(customer, restaurant, OrderStatus.DELIVERED);
        doPost(reviewUrl(second), customer, "{\"rating\":5}").andExpect(status().isCreated());
        forgetCachedEntities();

        doGet(listUrl(), null) // public, newest first
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[*].rating", contains(5, 4)))
            .andExpect(jsonPath("$.content[0].comment").value(nullValue()))
            .andExpect(jsonPath("$.totalElements").value(2));
        doGet("/api/restaurants/" + restaurant.getId(), null)
            .andExpect(jsonPath("$.rating").value(4.5))
            .andExpect(jsonPath("$.ratingCount").value(2));
        doGet("/api/orders/" + delivered.getId(), customer).andExpect(jsonPath("$.review.rating").value(4));
        doGet("/api/owner/orders/" + delivered.getId(), owner).andExpect(jsonPath("$.review.comment").value("Hot and fresh"));
    }

    @Test
    void anOrderCanBeReviewedOnlyOnce() throws Exception {
        doPost(reviewUrl(delivered), customer, "{\"rating\":5}").andExpect(status().isCreated());
        doPost(reviewUrl(delivered), customer, "{\"rating\":1}").andExpect(status().isConflict());
        forgetCachedEntities();

        doGet("/api/restaurants/" + restaurant.getId(), null)
            .andExpect(jsonPath("$.rating").value(5.0))
            .andExpect(jsonPath("$.ratingCount").value(1));
    }

    /** The owner's edit form knows nothing about ratings, so saving it must leave them alone. */
    @Test
    void editingTheRestaurantKeepsItsRating() throws Exception {
        doPost(reviewUrl(delivered), customer, "{\"rating\":4}").andExpect(status().isCreated());
        doPut("/api/owner/restaurants/" + restaurant.getId(), owner,
            "{\"name\":\"Spice Hub 2\",\"addressLine\":\"1 Main Street\",\"city\":\"Pune\",\"deliveryFee\":20,\"minOrderAmount\":100}").andExpect(status().isOk());
        forgetCachedEntities();

        doGet("/api/restaurants/" + restaurant.getId(), null)
            .andExpect(jsonPath("$.name").value("Spice Hub 2"))
            .andExpect(jsonPath("$.rating").value(4.0))
            .andExpect(jsonPath("$.ratingCount").value(1));
    }

    @Test
    void anOrderThatIsStillOnItsWayCannotBeReviewed() throws Exception {
        Order onItsWay = createOrder(customer, restaurant, OrderStatus.OUT_FOR_DELIVERY);

        doPost(reviewUrl(onItsWay), customer, "{\"rating\":5}").andExpect(status().isConflict());
        doGet("/api/orders/" + onItsWay.getId(), customer).andExpect(jsonPath("$.review").value(nullValue()));
    }

    @Test
    void ratingMustBeBetweenOneAndFiveAndTheCommentShort() throws Exception {
        for (String body : new String[] {"{\"rating\":0}", "{}", "{\"rating\":5,\"comment\":\"" + "x".repeat(1001) + "\"}"}) {
            doPost(reviewUrl(delivered), customer, body).andExpect(status().isBadRequest());
        }
        doPost(reviewUrl(delivered), customer, "{\"rating\":6}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details", hasItem("rating: must be less than or equal to 5")));
    }

    @Test
    void onlyTheOrdersCustomerCanReviewIt() throws Exception {
        User stranger = createUser("stranger@example.com", Role.CUSTOMER);

        doPost(reviewUrl(delivered), null, "{\"rating\":5}").andExpect(status().isUnauthorized());
        doPost(reviewUrl(delivered), owner, "{\"rating\":5}").andExpect(status().isForbidden());
        doPost(reviewUrl(delivered), stranger, "{\"rating\":5}").andExpect(status().isNotFound());
    }

    @Test
    void reviewsOfPendingOrUnknownRestaurantsAreNotFound() throws Exception {
        Restaurant pending = createRestaurant(owner, "Not Yet", "Pune", ApprovalStatus.PENDING);

        doGet(listUrl(), null).andExpect(status().isOk()).andExpect(jsonPath("$.content", empty()));
        doGet("/api/restaurants/" + pending.getId() + "/reviews", null).andExpect(status().isNotFound());
        doGet("/api/restaurants/999999/reviews", null).andExpect(status().isNotFound());
        doGet(listUrl() + "?size=51", null).andExpect(status().isBadRequest());
    }
}
