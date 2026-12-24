package com.thali.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
class AdminRestaurantControllerIT extends AbstractApiIT {

    private static final String BASE = "/api/admin/restaurants";

    private User admin;
    private User owner;

    @BeforeEach
    void setUp() {
        admin = createUser("admin@example.com", Role.ADMIN);
        owner = createUser("owner@example.com", Role.RESTAURANT_OWNER);
    }

    // ---- who may call these endpoints ----

    @Test
    void anonymousIs401() throws Exception {
        doGet(BASE, null).andExpect(status().isUnauthorized());
    }

    @Test
    void ownerCannotApproveHisOwnRestaurant() throws Exception {
        Restaurant mine = createRestaurant(owner, "Mine", "Pune", ApprovalStatus.PENDING);

        doPost(BASE + "/" + mine.getId() + "/approve", owner, "")
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.status").value(403));

        doGet("/api/restaurants", null).andExpect(jsonPath("$.content", hasSize(0))); // still hidden from customers
    }

    @Test
    void customerAndDeliveryPartnerAreForbidden() throws Exception {
        doGet(BASE, createUser("customer@example.com", Role.CUSTOMER)).andExpect(status().isForbidden());
        doGet(BASE, createUser("rider@example.com", Role.DELIVERY_PARTNER)).andExpect(status().isForbidden());
    }

    // ---- approval workflow ----

    @Test
    void listDefaultsToPendingRestaurants() throws Exception {
        createRestaurant(owner, "Waiting", "Pune", ApprovalStatus.PENDING);
        createRestaurant(owner, "Already approved", "Pune", ApprovalStatus.APPROVED);

        doGet(BASE, admin)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].name").value("Waiting"));
    }

    @Test
    void listCanFilterByStatus() throws Exception {
        createRestaurant(owner, "Rejected one", "Pune", ApprovalStatus.REJECTED);

        doGet(BASE + "?status=REJECTED", admin)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void unknownStatusFilterIs400() throws Exception {
        doGet(BASE + "?status=MAYBE", admin).andExpect(status().isBadRequest());
    }

    @Test
    void approveMakesRestaurantVisibleToCustomers() throws Exception {
        Restaurant pending = createRestaurant(owner, "New Place", "Pune", ApprovalStatus.PENDING);
        doGet("/api/restaurants", null).andExpect(jsonPath("$.content", hasSize(0)));

        doPost(BASE + "/" + pending.getId() + "/approve", admin, "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.approvalStatus").value("APPROVED"));

        doGet("/api/restaurants", null)
            .andExpect(jsonPath("$.content", hasSize(1)))
            .andExpect(jsonPath("$.content[0].name").value("New Place"));
    }

    @Test
    void rejectKeepsRestaurantHidden() throws Exception {
        Restaurant pending = createRestaurant(owner, "Bad Place", "Pune", ApprovalStatus.PENDING);

        doPost(BASE + "/" + pending.getId() + "/reject", admin, "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.approvalStatus").value("REJECTED"));

        doGet("/api/restaurants", null).andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void decidingTwiceIs409() throws Exception {
        Restaurant approved = createRestaurant(owner, "Done", "Pune", ApprovalStatus.APPROVED);

        doPost(BASE + "/" + approved.getId() + "/reject", admin, "").andExpect(status().isConflict());
    }

    @Test
    void unknownRestaurantIs404AndBadIdIs400() throws Exception {
        doPost(BASE + "/999999/approve", admin, "").andExpect(status().isNotFound());
        doPost(BASE + "/abc/approve", admin, "").andExpect(status().isBadRequest());
    }
}
