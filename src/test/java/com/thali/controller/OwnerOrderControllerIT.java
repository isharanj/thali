package com.thali.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thali.model.ApprovalStatus;
import com.thali.model.DeliveryAssignment;
import com.thali.model.DeliveryStatus;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.support.AbstractApiIT;
import java.math.BigDecimal;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@AutoConfigureMockMvc
@Transactional
class OwnerOrderControllerIT extends AbstractApiIT {

    private static final String BASE = "/api/owner/orders";
    private static final String[] ACTIONS = {"accept", "reject", "start-preparing"};

    /** The only owner actions that work, by "status:action". Everything else must be refused with 409. */
    private static final Map<String, OrderStatus> OWNER_MOVES = Map.of(
        "PLACED:accept", OrderStatus.ACCEPTED,
        "PLACED:reject", OrderStatus.CANCELLED,
        "ACCEPTED:start-preparing", OrderStatus.PREPARING);

    private User customer;
    private User owner;
    private User otherOwner;
    private Restaurant restaurant;

    @BeforeEach
    void setUp() {
        customer = createUser("customer@example.com", Role.CUSTOMER);
        owner = createUser("owner@example.com", Role.RESTAURANT_OWNER);
        otherOwner = createUser("other-owner@example.com", Role.RESTAURANT_OWNER);
        restaurant = createRestaurant(owner, "Spice Hub", "Pune", ApprovalStatus.APPROVED);
        restaurant.setLatitude(new BigDecimal("18.5204"));
        restaurant.setLongitude(new BigDecimal("73.8567"));
        restaurantRepository.save(restaurant);
    }

    private ResultActions perform(String action, Order order, User user) throws Exception {
        return doPost(BASE + "/" + order.getId() + "/" + action, user, "{}");
    }

    // ---- EVERY owner action in EVERY status (6 x 3 = 18 cases) ----

    static Stream<Arguments> everyOwnerActionInEveryStatus() {
        return Stream.of(OrderStatus.values()).flatMap(status ->
            Stream.of(ACTIONS).map(action -> Arguments.of(status, action, OWNER_MOVES.get(status + ":" + action))));
    }

    @ParameterizedTest(name = "owner {1} while {0} -> {2}")
    @MethodSource("everyOwnerActionInEveryStatus")
    void ownerActionIsAllowedOrRefusedExactlyAsTheRulebookSays(OrderStatus startStatus, String action, OrderStatus expectedNext) throws Exception {
        Order order = createOrder(customer, restaurant, startStatus);

        var result = perform(action, order, owner);

        if (expectedNext != null) {
            result.andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(expectedNext.name()))
                .andExpect(jsonPath("$.history[-1:].from").value(startStatus.name()))
                .andExpect(jsonPath("$.history[-1:].to").value(expectedNext.name()))
                .andExpect(jsonPath("$.history[-1:].changedByRole").value("RESTAURANT_OWNER"));
            assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus()).isEqualTo(expectedNext);
            assertThat(orderStatusHistoryRepository.findByOrderIdOrderByCreatedAtAscIdAsc(order.getId())).hasSize(1);
        } else {
            result.andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_TRANSITION"))
                .andExpect(jsonPath("$.message", containsString("an order that is " + startStatus)));
            assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus()).isEqualTo(startStatus); // unchanged
            assertThat(orderStatusHistoryRepository.findByOrderIdOrderByCreatedAtAscIdAsc(order.getId())).isEmpty(); // nothing recorded
            assertThat(deliveryAssignmentRepository.findByOrderId(order.getId())).isEmpty(); // no partner offered either
        }
    }

    @ParameterizedTest(name = "owner cannot pick up while {0}")
    @MethodSource("everyStatus")
    void theOwnerHasNoWayToPickUpOrDeliverTheirOwnOrders(OrderStatus status) throws Exception {
        Order order = createOrder(customer, restaurant, status);

        // those steps belong to the delivery partner; there is simply no owner endpoint for them
        doPost(BASE + "/" + order.getId() + "/pick-up", owner, "{}").andExpect(status().is4xxClientError());
        doPost(BASE + "/" + order.getId() + "/deliver", owner, "{}").andExpect(status().is4xxClientError());
        doPost(BASE + "/" + order.getId() + "/dispatch", owner, "{}").andExpect(status().is4xxClientError());
        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus()).isEqualTo(status);
    }

    static Stream<OrderStatus> everyStatus() {
        return Stream.of(OrderStatus.values());
    }

    // ---- who may call these endpoints ----

    @Test
    void anonymousIs401AndOtherRolesAre403() throws Exception {
        Order order = createOrder(customer, restaurant, OrderStatus.PLACED);
        User rider = createUser("rider@example.com", Role.DELIVERY_PARTNER);

        doGet(BASE, null).andExpect(status().isUnauthorized());
        perform("accept", order, null).andExpect(status().isUnauthorized());
        perform("assign", order, null).andExpect(status().isUnauthorized());
        for (User wrongRole : new User[] {customer, rider, createUser("admin@example.com", Role.ADMIN)}) {
            doGet(BASE, wrongRole).andExpect(status().isForbidden());
            for (String action : new String[] {"accept", "reject", "start-preparing", "assign"}) {
                perform(action, order, wrongRole).andExpect(status().isForbidden());
            }
        }
        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus()).isEqualTo(OrderStatus.PLACED);
    }

    @Test
    void anotherRestaurantsOwnerGets404ForEveryAction() throws Exception {
        Order order = createOrder(customer, restaurant, OrderStatus.PLACED);

        doGet(BASE + "/" + order.getId(), otherOwner).andExpect(status().isNotFound());
        for (String action : new String[] {"accept", "reject", "start-preparing", "assign"}) {
            perform(action, order, otherOwner).andExpect(status().isNotFound());
        }
        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus()).isEqualTo(OrderStatus.PLACED);
    }

    // ---- the kitchen starts cooking: a delivery partner is offered the order ----

    @Test
    void startPreparingOffersTheOrderToTheNearestOnDutyPartner() throws Exception {
        User near = createOnDutyPartner("near@example.com", "18.5304", "73.8567");   // ~1.1 km away
        createOnDutyPartner("far@example.com", "18.5704", "73.8567");                // ~5.6 km away
        Order order = createOrder(customer, restaurant, OrderStatus.ACCEPTED);

        perform("start-preparing", order, owner)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PREPARING"))
            .andExpect(jsonPath("$.delivery.status").value("ASSIGNED"))
            .andExpect(jsonPath("$.delivery.partnerName").value("Test DELIVERY_PARTNER"));

        DeliveryAssignment assignment = deliveryAssignmentRepository.findByOrderId(order.getId()).orElseThrow();
        assertThat(assignment.getPartner().getId()).isEqualTo(near.getId());
        assertThat(assignment.getStatus()).isEqualTo(DeliveryStatus.ASSIGNED);
        doGet("/api/delivery/assignments", near).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void partnersWhoAreOffDutyOrInactiveAreNeverOffered() throws Exception {
        User offDuty = createOnDutyPartner("off@example.com", "18.5304", "73.8567");
        var profile = partnerProfileRepository.findByUserId(offDuty.getId()).orElseThrow();
        profile.update(profile.getLatitude(), profile.getLongitude(), false, java.time.LocalDateTime.now());
        partnerProfileRepository.saveAndFlush(profile);
        User inactive = createOnDutyPartner("inactive@example.com", "18.5304", "73.8567");
        inactive.setActive(false);
        userRepository.saveAndFlush(inactive);
        Order order = createOrder(customer, restaurant, OrderStatus.ACCEPTED);

        perform("start-preparing", order, owner)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PREPARING"))
            .andExpect(jsonPath("$.delivery").doesNotExist()); // order proceeds, just without a partner yet

        assertThat(deliveryAssignmentRepository.findByOrderId(order.getId())).isEmpty();
    }

    @Test
    void startPreparingWithNobodyOnDutyStillWorks() throws Exception {
        Order order = createOrder(customer, restaurant, OrderStatus.ACCEPTED);

        perform("start-preparing", order, owner)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PREPARING"))
            .andExpect(jsonPath("$.delivery").doesNotExist());
    }

    // ---- assigning (again) ----

    @Test
    void assignOffersAPreparingOrderThatHasNoPartnerYet() throws Exception {
        Order order = createOrder(customer, restaurant, OrderStatus.PREPARING);
        User rider = createOnDutyPartner("rider@example.com", "18.5304", "73.8567");

        perform("assign", order, owner)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.delivery.status").value("ASSIGNED"));

        assertThat(deliveryAssignmentRepository.findByOrderId(order.getId()).orElseThrow().getPartner().getId()).isEqualTo(rider.getId());
    }

    @Test
    void assignMovesAnUnacceptedOfferToSomeoneElse() throws Exception {
        User near = createOnDutyPartner("near@example.com", "18.5304", "73.8567");
        User far = createOnDutyPartner("far@example.com", "18.5704", "73.8567");
        Order order = createOrder(customer, restaurant, OrderStatus.PREPARING);
        deliveryAssignmentRepository.save(new DeliveryAssignment(order, near)); // near was offered it, never answered

        perform("assign", order, owner).andExpect(status().isOk());

        DeliveryAssignment assignment = deliveryAssignmentRepository.findByOrderId(order.getId()).orElseThrow();
        assertThat(assignment.getPartner().getId()).isEqualTo(far.getId());
        assertThat(assignment.getStatus()).isEqualTo(DeliveryStatus.ASSIGNED);
    }

    @Test
    void assignIsRefusedOnceAPartnerAccepted() throws Exception {
        User rider = createOnDutyPartner("rider@example.com", "18.5304", "73.8567");
        createOnDutyPartner("other@example.com", "18.5704", "73.8567");
        Order order = createOrder(customer, restaurant, OrderStatus.PREPARING);
        DeliveryAssignment accepted = new DeliveryAssignment(order, rider);
        accepted.setStatus(DeliveryStatus.ACCEPTED);
        deliveryAssignmentRepository.save(accepted);

        perform("assign", order, owner)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("already accepted")));

        assertThat(deliveryAssignmentRepository.findByOrderId(order.getId()).orElseThrow().getPartner().getId()).isEqualTo(rider.getId());
    }

    @Test
    void assignIsRefusedWhenTheOrderIsNotBeingPrepared() throws Exception {
        createOnDutyPartner("rider@example.com", "18.5304", "73.8567");
        for (OrderStatus other : new OrderStatus[] {OrderStatus.PLACED, OrderStatus.ACCEPTED, OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERED, OrderStatus.CANCELLED}) {
            Order order = createOrder(customer, restaurant, other);

            perform("assign", order, owner)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("PREPARING")));
            assertThat(deliveryAssignmentRepository.findByOrderId(order.getId())).as("assignment for %s", other).isEmpty();
        }
    }

    @Test
    void assignWithNobodyAvailableIs409() throws Exception {
        Order order = createOrder(customer, restaurant, OrderStatus.PREPARING);

        perform("assign", order, owner)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("No delivery partner is available")));
    }

    // ---- other owner features ----

    @Test
    void rejectRecordsTheReason() throws Exception {
        Order order = createOrder(customer, restaurant, OrderStatus.PLACED);

        doPost(BASE + "/" + order.getId() + "/reject", owner, "{\"reason\":\"Out of paneer\"}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"))
            .andExpect(jsonPath("$.history[-1:].note").value("Out of paneer"));
    }

    @Test
    void rejectWorksWithoutABody() throws Exception {
        Order order = createOrder(customer, restaurant, OrderStatus.PLACED);

        doPost(BASE + "/" + order.getId() + "/reject", owner, "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.history[-1:].note").value("Rejected by restaurant"));
    }

    // ---- reading orders ----

    @Test
    void listShowsOnlyOrdersOfMyRestaurantsWithOptionalStatusFilterAndPaging() throws Exception {
        createOrder(customer, restaurant, OrderStatus.PLACED);
        createOrder(customer, restaurant, OrderStatus.PLACED);
        createOrder(customer, restaurant, OrderStatus.DELIVERED);
        Restaurant theirs = createRestaurant(otherOwner, "Theirs", "Pune", ApprovalStatus.APPROVED);
        createOrder(customer, theirs, OrderStatus.PLACED);

        doGet(BASE, owner).andExpect(jsonPath("$.totalElements").value(3));
        doGet(BASE + "?status=PLACED", owner).andExpect(jsonPath("$.totalElements").value(2));
        doGet(BASE + "?status=DELIVERED", owner).andExpect(jsonPath("$.totalElements").value(1));
        doGet(BASE + "?status=CANCELLED", owner).andExpect(jsonPath("$.totalElements").value(0));
        doGet(BASE + "?size=2&page=1", owner)
            .andExpect(jsonPath("$.content", hasSize(1)))
            .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void listInputIsValidated() throws Exception {
        doGet(BASE + "?status=SHIPPED", owner).andExpect(status().isBadRequest());
        doGet(BASE + "?size=0", owner).andExpect(status().isBadRequest());
        doGet(BASE + "?page=-1", owner).andExpect(status().isBadRequest());
    }

    @Test
    void detailShowsLinesCustomerBillAndTimeline() throws Exception {
        Order order = createOrder(customer, restaurant, OrderStatus.PLACED);

        doGet(BASE + "/" + order.getId(), owner)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.restaurantName").value("Spice Hub"))
            .andExpect(jsonPath("$.customerName").value("Test CUSTOMER"))
            .andExpect(jsonPath("$.deliveryAddress").value("4 FC Road, Pune 411004"))
            .andExpect(jsonPath("$.breakdown.total").value(100.0));
        doGet(BASE + "/999999", owner).andExpect(status().isNotFound());
        doGet(BASE + "/abc", owner).andExpect(status().isBadRequest());
    }
}
