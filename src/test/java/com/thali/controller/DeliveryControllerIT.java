package com.thali.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thali.model.ApprovalStatus;
import com.thali.model.DeliveryAssignment;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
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
class DeliveryControllerIT extends AbstractApiIT {

    private static final String URL = "/api/delivery/assignments";


    private User customer;
    private Restaurant restaurant;
    private User riderOne;
    private User riderTwo;

    @BeforeEach
    void setUp() {
        customer = createUser("customer@example.com", Role.CUSTOMER);
        User owner = createUser("owner@example.com", Role.RESTAURANT_OWNER);
        restaurant = createRestaurant(owner, "Spice Hub", "Pune", ApprovalStatus.APPROVED);
        riderOne = createUser("rider1@example.com", Role.DELIVERY_PARTNER);
        riderTwo = createUser("rider2@example.com", Role.DELIVERY_PARTNER);
    }

    private void assign(User rider, String address) {
        Order order = orderRepository.save(new Order(customer, restaurant, address));
        deliveryAssignmentRepository.save(new DeliveryAssignment(order, rider));
    }

    private Order assignWithStatus(User rider, OrderStatus status) {
        Order order = createOrder(customer, restaurant, status);
        deliveryAssignmentRepository.save(new DeliveryAssignment(order, rider));
        return order;
    }

    // ---- the partner's profile: position and on-duty switch ----

    @Test
    void profileStartsOffDutyWithNoPosition() throws Exception {
        doGet("/api/delivery/profile", riderOne)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.available").value(false))
            .andExpect(jsonPath("$.latitude").doesNotExist());
    }

    @Test
    void partnerCanGoOnDutyAndMoveAround() throws Exception {
        doPut("/api/delivery/profile", riderOne, "{\"latitude\":18.5204,\"longitude\":73.8567,\"available\":true}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.available").value(true))
            .andExpect(jsonPath("$.latitude").value(18.5204))
            .andExpect(jsonPath("$.locationUpdatedAt").exists());
        doPut("/api/delivery/profile", riderOne, "{\"latitude\":18.6,\"longitude\":73.9,\"available\":false}")
            .andExpect(jsonPath("$.available").value(false))
            .andExpect(jsonPath("$.latitude").value(18.6));
        doGet("/api/delivery/profile", riderOne).andExpect(jsonPath("$.longitude").value(73.9));
        doGet("/api/delivery/profile", riderTwo).andExpect(jsonPath("$.available").value(false)); // profiles are per partner
    }

    @Test
    void profileInputIsValidated() throws Exception {
        doPut("/api/delivery/profile", riderOne, "{}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details", org.hamcrest.Matchers.hasItem("latitude: must not be null")))
            .andExpect(jsonPath("$.details", org.hamcrest.Matchers.hasItem("available: must not be null")));
        doPut("/api/delivery/profile", riderOne, "{\"latitude\":91,\"longitude\":181,\"available\":true}").andExpect(status().isBadRequest());
    }

    @Test
    void onlyDeliveryPartnersHaveAProfile() throws Exception {
        doGet("/api/delivery/profile", null).andExpect(status().isUnauthorized());
        doGet("/api/delivery/profile", customer).andExpect(status().isForbidden());
        doPut("/api/delivery/profile", customer, "{\"latitude\":1,\"longitude\":1,\"available\":true}").andExpect(status().isForbidden());
    }

    // ---- accepting and picking up ----

    @Test
    void partnerAcceptsAnOfferedDelivery() throws Exception {
        Order order = assignWithStatus(riderOne, OrderStatus.PREPARING);

        doPost("/api/delivery/orders/" + order.getId() + "/accept", riderOne, "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PREPARING"))             // the ORDER does not change yet
            .andExpect(jsonPath("$.delivery.status").value("ACCEPTED"));

        DeliveryAssignment assignment = deliveryAssignmentRepository.findByOrderId(order.getId()).orElseThrow();
        org.assertj.core.api.Assertions.assertThat(assignment.getAcceptedAt()).isNotNull();
    }

    @Test
    void acceptingTwiceIs409() throws Exception {
        Order order = assignWithStatus(riderOne, OrderStatus.PREPARING);
        doPost("/api/delivery/orders/" + order.getId() + "/accept", riderOne, "").andExpect(status().isOk());

        doPost("/api/delivery/orders/" + order.getId() + "/accept", riderOne, "")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("ACCEPTED")));
    }

    @Test
    void anotherPartnerCannotAcceptOrPickUpSomeoneElsesDelivery() throws Exception {
        Order order = assignWithStatus(riderOne, OrderStatus.PREPARING);

        doPost("/api/delivery/orders/" + order.getId() + "/accept", riderTwo, "").andExpect(status().isNotFound());
        doPost("/api/delivery/orders/" + order.getId() + "/pick-up", riderTwo, "").andExpect(status().isNotFound());
        org.assertj.core.api.Assertions.assertThat(deliveryAssignmentRepository.findByOrderId(order.getId()).orElseThrow().getStatus())
            .isEqualTo(com.thali.model.DeliveryStatus.ASSIGNED);
    }

    @Test
    void pickUpNeedsAcceptanceFirst() throws Exception {
        Order order = assignWithStatus(riderOne, OrderStatus.PREPARING);

        doPost("/api/delivery/orders/" + order.getId() + "/pick-up", riderOne, "")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("Accept the delivery before picking it up"));
        org.assertj.core.api.Assertions.assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus()).isEqualTo(OrderStatus.PREPARING);
    }

    @Test
    void pickUpAfterAcceptanceMovesTheOrderOutForDelivery() throws Exception {
        Order order = assignWithStatus(riderOne, OrderStatus.PREPARING);
        doPost("/api/delivery/orders/" + order.getId() + "/accept", riderOne, "").andExpect(status().isOk());

        doPost("/api/delivery/orders/" + order.getId() + "/pick-up", riderOne, "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("OUT_FOR_DELIVERY"))
            .andExpect(jsonPath("$.delivery.status").value("PICKED_UP"))
            .andExpect(jsonPath("$.history[-1:].changedByRole").value("DELIVERY_PARTNER"));

        DeliveryAssignment assignment = deliveryAssignmentRepository.findByOrderId(order.getId()).orElseThrow();
        org.assertj.core.api.Assertions.assertThat(assignment.getPickedUpAt()).isNotNull();
    }

    @Test
    void pickingUpTwiceIs409() throws Exception {
        Order order = assignWithStatus(riderOne, OrderStatus.PREPARING);
        doPost("/api/delivery/orders/" + order.getId() + "/accept", riderOne, "").andExpect(status().isOk());
        doPost("/api/delivery/orders/" + order.getId() + "/pick-up", riderOne, "").andExpect(status().isOk());

        doPost("/api/delivery/orders/" + order.getId() + "/pick-up", riderOne, "").andExpect(status().isConflict());
    }

    @Test
    void foodThatIsNotBeingPreparedCannotBePickedUp() throws Exception {
        for (OrderStatus notReady : new OrderStatus[] {OrderStatus.PLACED, OrderStatus.ACCEPTED}) {
            Order order = assignWithStatus(riderOne, notReady);
            doPost("/api/delivery/orders/" + order.getId() + "/accept", riderOne, "").andExpect(status().isOk());

            doPost("/api/delivery/orders/" + order.getId() + "/pick-up", riderOne, "")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_TRANSITION"));
            org.assertj.core.api.Assertions.assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus()).isEqualTo(notReady);
        }
    }

    @Test
    void acceptAndPickUpAreClosedToOtherRoles() throws Exception {
        Order order = assignWithStatus(riderOne, OrderStatus.PREPARING);

        for (String step : new String[] {"accept", "pick-up", "deliver"}) {
            String url = "/api/delivery/orders/" + order.getId() + "/" + step;
            doPost(url, null, "").andExpect(status().isUnauthorized());
            doPost(url, customer, "").andExpect(status().isForbidden());
            doPost(url, restaurant.getOwner(), "").andExpect(status().isForbidden());
        }
    }

    // ---- sharing the position on the way ----

    private static final String POSITION = "{\"latitude\":18.5204,\"longitude\":73.8567}";

    private Order onTheWay() throws Exception {
        Order order = assignWithStatus(riderOne, OrderStatus.PREPARING);
        doPost("/api/delivery/orders/" + order.getId() + "/accept", riderOne, "").andExpect(status().isOk());
        doPost("/api/delivery/orders/" + order.getId() + "/pick-up", riderOne, "").andExpect(status().isOk());
        return order;
    }

    @Test
    void theCustomerSeesTheRiderOnlyBetweenPickUpAndDelivery() throws Exception {
        Order order = onTheWay();
        String tracking = "/api/orders/" + order.getId() + "/tracking";
        doGet(tracking, customer).andExpect(status().isOk()).andExpect(jsonPath("$.rider").isEmpty()); // no position sent yet

        doPut("/api/delivery/orders/" + order.getId() + "/position", riderOne, POSITION).andExpect(status().isNoContent());
        doGet(tracking, customer)
            .andExpect(jsonPath("$.rider.latitude").value(18.5204))
            .andExpect(jsonPath("$.rider.longitude").value(73.8567))
            .andExpect(jsonPath("$.rider.at").exists());

        doPost("/api/delivery/orders/" + order.getId() + "/deliver", riderOne, "").andExpect(status().isOk());
        doGet(tracking, customer).andExpect(jsonPath("$.rider").isEmpty());
        org.assertj.core.api.Assertions.assertThat(deliveryAssignmentRepository.findByOrderId(order.getId()).orElseThrow().getRiderLatitude()).isNull();
    }

    @Test
    void aPositionBeforePickUpOrAfterDeliveryIs409() throws Exception {
        Order order = assignWithStatus(riderOne, OrderStatus.PREPARING);
        String url = "/api/delivery/orders/" + order.getId() + "/position";
        doPut(url, riderOne, POSITION).andExpect(status().isConflict());

        Order delivered = onTheWay();
        doPost("/api/delivery/orders/" + delivered.getId() + "/deliver", riderOne, "").andExpect(status().isOk());
        doPut("/api/delivery/orders/" + delivered.getId() + "/position", riderOne, POSITION).andExpect(status().isConflict());
    }

    @Test
    void onlyTheRiderOfTheOrderMaySendItsPosition() throws Exception {
        String url = "/api/delivery/orders/" + onTheWay().getId() + "/position";

        doPut(url, null, POSITION).andExpect(status().isUnauthorized());
        doPut(url, customer, POSITION).andExpect(status().isForbidden());
        doPut(url, restaurant.getOwner(), POSITION).andExpect(status().isForbidden());
        doPut(url, riderTwo, POSITION).andExpect(status().isNotFound());
    }

    @Test
    void positionInputIsValidated() throws Exception {
        String url = "/api/delivery/orders/" + onTheWay().getId() + "/position";

        doPut(url, riderOne, "{}").andExpect(status().isBadRequest());
        doPut(url, riderOne, "{\"latitude\":91,\"longitude\":73}").andExpect(status().isBadRequest());
        doPut(url, riderOne, "{\"latitude\":18,\"longitude\":181}").andExpect(status().isBadRequest());
    }

    // ---- marking an order delivered ----

    @Test
    void assignedPartnerCanMarkAnOutForDeliveryOrderDelivered() throws Exception {
        Order order = assignWithStatus(riderOne, OrderStatus.OUT_FOR_DELIVERY);

        doPost("/api/delivery/orders/" + order.getId() + "/deliver", riderOne, "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("DELIVERED"))
            .andExpect(jsonPath("$.history[-1:].from").value("OUT_FOR_DELIVERY"))
            .andExpect(jsonPath("$.history[-1:].to").value("DELIVERED"))
            .andExpect(jsonPath("$.history[-1:].changedByRole").value("DELIVERY_PARTNER"));

        DeliveryAssignment assignment = deliveryAssignmentRepository.findByOrderId(order.getId()).orElseThrow();
        org.assertj.core.api.Assertions.assertThat(assignment.getStatus()).isEqualTo(com.thali.model.DeliveryStatus.DELIVERED);
        org.assertj.core.api.Assertions.assertThat(assignment.getDeliveredAt()).isNotNull();
    }

    @Test
    void anotherPartnerCannotDeliverSomeoneElsesOrder() throws Exception {
        Order order = assignWithStatus(riderOne, OrderStatus.OUT_FOR_DELIVERY);

        doPost("/api/delivery/orders/" + order.getId() + "/deliver", riderTwo, "").andExpect(status().isNotFound());

        org.assertj.core.api.Assertions.assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus())
            .isEqualTo(OrderStatus.OUT_FOR_DELIVERY);
    }

    @Test
    void deliveringAnOrderThatIsNotOutForDeliveryIs409() throws Exception {
        for (OrderStatus notYet : new OrderStatus[] {OrderStatus.PLACED, OrderStatus.ACCEPTED, OrderStatus.PREPARING}) {
            Order order = assignWithStatus(riderOne, notYet);

            doPost("/api/delivery/orders/" + order.getId() + "/deliver", riderOne, "")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_TRANSITION"));
            org.assertj.core.api.Assertions.assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus()).isEqualTo(notYet);
        }
    }

    @Test
    void deliveringTwiceIs409() throws Exception {
        Order order = assignWithStatus(riderOne, OrderStatus.OUT_FOR_DELIVERY);
        doPost("/api/delivery/orders/" + order.getId() + "/deliver", riderOne, "").andExpect(status().isOk());

        doPost("/api/delivery/orders/" + order.getId() + "/deliver", riderOne, "")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("finished")));
    }

    @Test
    void unknownOrderIs404AndBadIdIs400AndOtherRolesAre403() throws Exception {
        Order order = assignWithStatus(riderOne, OrderStatus.OUT_FOR_DELIVERY);
        String url = "/api/delivery/orders/" + order.getId() + "/deliver";

        doPost("/api/delivery/orders/999999/deliver", riderOne, "").andExpect(status().isNotFound());
        doPost("/api/delivery/orders/abc/deliver", riderOne, "").andExpect(status().isBadRequest());
        doPost(url, null, "").andExpect(status().isUnauthorized());
        doPost(url, customer, "").andExpect(status().isForbidden());
        doPost(url, restaurant.getOwner(), "").andExpect(status().isForbidden());
        doPost(url, createUser("admin@example.com", Role.ADMIN), "").andExpect(status().isForbidden());
        org.assertj.core.api.Assertions.assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus())
            .isEqualTo(OrderStatus.OUT_FOR_DELIVERY);
    }

    @Test
    void anonymousIs401() throws Exception {
        doGet(URL, null).andExpect(status().isUnauthorized());
    }

    @Test
    void customerAndOwnerAndAdminCannotSeeDeliveries() throws Exception {
        doGet(URL, customer).andExpect(status().isForbidden());
        doGet(URL, restaurant.getOwner()).andExpect(status().isForbidden());
        doGet(URL, createUser("admin@example.com", Role.ADMIN)).andExpect(status().isForbidden());
    }

    @Test
    void partnerSeesOnlyTheirOwnAssignments() throws Exception {
        assign(riderOne, "Address for rider one");
        assign(riderTwo, "Address for rider two");

        doGet(URL, riderOne)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].deliveryAddress").value("Address for rider one"))
            .andExpect(jsonPath("$[0].restaurantName").value("Spice Hub"))
            .andExpect(jsonPath("$[0].status").value("ASSIGNED"));

        doGet(URL, riderTwo)
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].deliveryAddress").value("Address for rider two"));
    }

    @Test
    void partnerWithoutAssignmentsGetsEmptyList() throws Exception {
        assign(riderTwo, "Not for rider one");

        doGet(URL, riderOne).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
    }
}
