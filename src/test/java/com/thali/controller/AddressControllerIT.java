package com.thali.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thali.model.Role;
import com.thali.model.User;
import com.thali.support.AbstractApiIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.transaction.annotation.Transactional;

@AutoConfigureMockMvc
@Transactional
class AddressControllerIT extends AbstractApiIT {

    private static final String URL = "/api/addresses";

    private User customer;

    @BeforeEach
    void setUp() {
        customer = createUser("customer@example.com", Role.CUSTOMER);
    }

    private static String address(String label, boolean makeDefault) {
        return """
            {"label":"%s","line1":"4 FC Road","line2":"Flat 4","city":"Pune","postalCode":"411004","makeDefault":%s}
            """.formatted(label, makeDefault);
    }

    @Test
    void anonymousIs401AndOtherRolesAre403() throws Exception {
        doGet(URL, null).andExpect(status().isUnauthorized());
        doGet(URL, createUser("owner@example.com", Role.RESTAURANT_OWNER)).andExpect(status().isForbidden());
        doPost(URL, createUser("rider@example.com", Role.DELIVERY_PARTNER), address("Home", false)).andExpect(status().isForbidden());
    }

    @Test
    void firstAddressIsAutomaticallyTheDefault() throws Exception {
        doPost(URL, customer, address("Home", false))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.label").value("Home"))
            .andExpect(jsonPath("$.line2").value("Flat 4"))
            .andExpect(jsonPath("$.defaultAddress").value(true));
    }

    @Test
    void makeDefaultMovesTheDefaultAndTheListPutsItFirst() throws Exception {
        doPost(URL, customer, address("Home", false)).andExpect(status().isCreated());
        doPost(URL, customer, address("Office", false)).andExpect(jsonPath("$.defaultAddress").value(false));
        doPost(URL, customer, address("Parents", true)).andExpect(jsonPath("$.defaultAddress").value(true));

        doGet(URL, customer)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(3)))
            .andExpect(jsonPath("$[0].label").value("Parents"))
            .andExpect(jsonPath("$[*].defaultAddress", contains(true, false, false)));
    }

    @Test
    void customersSeeOnlyTheirOwnAddresses() throws Exception {
        doPost(URL, customer, address("Home", false)).andExpect(status().isCreated());

        doGet(URL, createUser("other@example.com", Role.CUSTOMER)).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void inputIsValidated() throws Exception {
        doPost(URL, customer, """
            {"label":"","line1":"","city":"","postalCode":"!!","latitude":123,"longitude":500}
            """)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details", hasItem("label: must not be blank")))
            .andExpect(jsonPath("$.details", hasItem("line1: must not be blank")))
            .andExpect(jsonPath("$.details", hasItem("city: must not be blank")))
            .andExpect(jsonPath("$.details", hasItem("postalCode: must be 3-20 letters, digits, spaces or dashes")))
            .andExpect(jsonPath("$.details", hasItem("latitude: must be less than or equal to 90")));
    }
}
