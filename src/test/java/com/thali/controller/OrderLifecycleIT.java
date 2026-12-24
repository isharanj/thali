package com.thali.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.thali.model.Address;
import com.thali.model.ApprovalStatus;
import com.thali.model.MenuItem;
import com.thali.model.OrderStatus;
import com.thali.model.OrderStatusHistory;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.pattern.observer.DeliveryAssignedEvent;
import com.thali.pattern.observer.OrderStatusChangedEvent;
import com.thali.support.AbstractApiIT;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * End to end through the real API: cart -> checkout -> kitchen -> delivery partner accepts, picks up, delivers.
 * Checks the order_status_history rows and the events the observers listen to. (The observers run after COMMIT,
 * which a rolled-back test transaction never reaches, so here we check the events are published;
 * NotificationObserversTest checks what the observers do with them.)
 */
@AutoConfigureMockMvc
@Transactional
@RecordApplicationEvents
class OrderLifecycleIT extends AbstractApiIT {

    @Autowired ApplicationEvents events;

    private User customer;
    private User owner;
    private User rider;
    private MenuItem paneer;
    private Address address;

    @BeforeEach
    void setUp() {
        customer = createUser("customer@example.com", Role.CUSTOMER);
        owner = createUser("owner@example.com", Role.RESTAURANT_OWNER);
        rider = createOnDutyPartner("rider@example.com", "18.5304", "73.8567");
        Restaurant restaurant = createRestaurant(owner, "Spice Hub", "Pune", ApprovalStatus.APPROVED);
        restaurant.setLatitude(new BigDecimal("18.5204"));
        restaurant.setLongitude(new BigDecimal("73.8567"));
        restaurantRepository.save(restaurant);
        paneer = createItem(createCategory(restaurant, "Mains"), "Paneer Tikka", "180.00", true, true);
        address = createAddress(customer);
    }

    private long placeOrder() throws Exception {
        doPost("/api/cart/items", customer, "{\"menuItemId\":" + paneer.getId() + ",\"quantity\":1}").andExpect(status().isOk());
        String body = doPost("/api/orders", customer, "{\"addressId\":" + address.getId() + ",\"paymentMethod\":\"CASH_ON_DELIVERY\"}")
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private void ownerDoes(long orderId, String action) throws Exception {
        doPost("/api/owner/orders/" + orderId + "/" + action, owner, "{}").andExpect(status().isOk());
    }

    private void riderDoes(long orderId, String step) throws Exception {
        doPost("/api/delivery/orders/" + orderId + "/" + step, rider, "").andExpect(status().isOk());
    }

    private List<OrderStatus> publishedStatuses() {
        return events.stream(OrderStatusChangedEvent.class).map(OrderStatusChangedEvent::to).toList();
    }

    private List<OrderStatusHistory> history(long orderId) {
        return orderStatusHistoryRepository.findByOrderIdOrderByCreatedAtAscIdAsc(orderId);
    }

    @Test
    void fullHappyPathIsRecordedAndPublishedStepByStep() throws Exception {
        long orderId = placeOrder();
        ownerDoes(orderId, "accept");
        ownerDoes(orderId, "start-preparing");   // also offers the order to the on-duty rider
        riderDoes(orderId, "accept");
        riderDoes(orderId, "pick-up");
        riderDoes(orderId, "deliver");

        // The customer sees the finished order, its delivery and its whole timeline.
        doGet("/api/orders/" + orderId, customer)
            .andExpect(jsonPath("$.status").value("DELIVERED"))
            .andExpect(jsonPath("$.delivery.status").value("DELIVERED"))
            .andExpect(jsonPath("$.delivery.partnerName").value("Test DELIVERY_PARTNER"))
            .andExpect(jsonPath("$.history", hasSize(5)))
            .andExpect(jsonPath("$.history[*].to", contains("PLACED", "ACCEPTED", "PREPARING", "OUT_FOR_DELIVERY", "DELIVERED")))
            .andExpect(jsonPath("$.history[*].changedByRole",
                contains("CUSTOMER", "RESTAURANT_OWNER", "RESTAURANT_OWNER", "DELIVERY_PARTNER", "DELIVERY_PARTNER")));

        assertThat(history(orderId)).extracting(OrderStatusHistory::getFromStatus)
            .containsExactly(null, OrderStatus.PLACED, OrderStatus.ACCEPTED, OrderStatus.PREPARING, OrderStatus.OUT_FOR_DELIVERY);
        assertThat(publishedStatuses())
            .containsExactly(OrderStatus.PLACED, OrderStatus.ACCEPTED, OrderStatus.PREPARING, OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERED);
    }

    @Test
    void theCustomerSeesTheDeliveryProgressAtEveryStep() throws Exception {
        long orderId = placeOrder();
        doGet("/api/orders/" + orderId, customer).andExpect(jsonPath("$.delivery").doesNotExist());

        ownerDoes(orderId, "accept");
        ownerDoes(orderId, "start-preparing");
        doGet("/api/orders/" + orderId, customer).andExpect(jsonPath("$.delivery.status").value("ASSIGNED"));
        riderDoes(orderId, "accept");
        doGet("/api/orders/" + orderId, customer)
            .andExpect(jsonPath("$.status").value("PREPARING"))            // accepting the delivery does not move the order
            .andExpect(jsonPath("$.delivery.status").value("ACCEPTED"));
        riderDoes(orderId, "pick-up");
        doGet("/api/orders/" + orderId, customer)
            .andExpect(jsonPath("$.status").value("OUT_FOR_DELIVERY"))
            .andExpect(jsonPath("$.delivery.status").value("PICKED_UP"));
    }

    @Test
    void theBillOnTheOrderMatchesTheQuoteTheCustomerSawBeforeOrdering() throws Exception {
        doPost("/api/cart/items", customer, "{\"menuItemId\":" + paneer.getId() + ",\"quantity\":2}").andExpect(status().isOk());
        String quote = doGet("/api/cart/quote", customer).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        String order = doPost("/api/orders", customer, "{\"addressId\":" + address.getId() + ",\"paymentMethod\":\"UPI\"}")
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<Object>read(order, "$.breakdown")).isEqualTo(JsonPath.<Object>read(quote, "$.breakdown"));
    }

    @Test
    void theEventsCarryWhatTheObserversNeed() throws Exception {
        long orderId = placeOrder();
        ownerDoes(orderId, "accept");
        ownerDoes(orderId, "start-preparing");

        List<OrderStatusChangedEvent> published = events.stream(OrderStatusChangedEvent.class).toList();
        assertThat(published).allSatisfy(event -> {
            assertThat(event.orderId()).isEqualTo(orderId);
            assertThat(event.customerEmail()).isEqualTo("customer@example.com");
            assertThat(event.restaurantOwnerEmail()).isEqualTo("owner@example.com");
            assertThat(event.restaurantName()).isEqualTo("Spice Hub");
        });
        assertThat(published.get(0).from()).isNull();
        assertThat(published.get(0).actorRole()).isEqualTo(Role.CUSTOMER);

        // The partner is told through their own event, published when the kitchen starts cooking.
        assertThat(events.stream(DeliveryAssignedEvent.class).toList()).singleElement().satisfies(event -> {
            assertThat(event.orderId()).isEqualTo(orderId);
            assertThat(event.partnerEmail()).isEqualTo("rider@example.com");
            assertThat(event.restaurantName()).isEqualTo("Spice Hub");
        });
    }

    @Test
    void customerCancelAfterAcceptanceIsRecordedAndPublished() throws Exception {
        long orderId = placeOrder();
        ownerDoes(orderId, "accept");

        doPost("/api/orders/" + orderId + "/cancel", customer, "{\"reason\":\"plans changed\"}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertThat(publishedStatuses()).containsExactly(OrderStatus.PLACED, OrderStatus.ACCEPTED, OrderStatus.CANCELLED);
        assertThat(history(orderId)).hasSize(3);
        assertThat(events.stream(OrderStatusChangedEvent.class).reduce((first, second) -> second).orElseThrow().actorRole())
            .isEqualTo(Role.CUSTOMER);
        assertThat(events.stream(DeliveryAssignedEvent.class).count()).isZero(); // nobody was bothered
    }

    @Test
    void restaurantRejectionIsRecordedAsTheRestaurantsAction() throws Exception {
        long orderId = placeOrder();

        doPost("/api/owner/orders/" + orderId + "/reject", owner, "{\"reason\":\"closing early\"}").andExpect(status().isOk());

        assertThat(publishedStatuses()).containsExactly(OrderStatus.PLACED, OrderStatus.CANCELLED);
        assertThat(events.stream(OrderStatusChangedEvent.class).reduce((first, second) -> second).orElseThrow().actorRole())
            .isEqualTo(Role.RESTAURANT_OWNER);
        doGet("/api/orders/" + orderId, customer).andExpect(jsonPath("$.history[-1:].note").value("closing early"));
    }

    @Test
    void refusedChangesLeaveNoHistoryAndPublishNoEvent() throws Exception {
        long orderId = placeOrder();
        ownerDoes(orderId, "accept");
        ownerDoes(orderId, "start-preparing");
        int historyBefore = history(orderId).size();
        int eventsBefore = publishedStatuses().size();

        doPost("/api/orders/" + orderId + "/cancel", customer, "{}").andExpect(status().isConflict());           // too late to cancel
        doPost("/api/owner/orders/" + orderId + "/accept", owner, "{}").andExpect(status().isConflict());         // already past that
        doPost("/api/delivery/orders/" + orderId + "/pick-up", rider, "").andExpect(status().isConflict());      // must accept first
        doPost("/api/delivery/orders/" + orderId + "/deliver", rider, "").andExpect(status().isConflict());      // not picked up yet

        assertThat(history(orderId)).hasSize(historyBefore);
        assertThat(publishedStatuses()).hasSize(eventsBefore);
        assertThat(orderRepository.findById(orderId).orElseThrow().getStatus()).isEqualTo(OrderStatus.PREPARING);
    }

    @Test
    void thePartnerMustAcceptBeforePickingUp() throws Exception {
        long orderId = placeOrder();
        ownerDoes(orderId, "accept");
        ownerDoes(orderId, "start-preparing");

        doPost("/api/delivery/orders/" + orderId + "/pick-up", rider, "")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("Accept the delivery before picking it up")));
        riderDoes(orderId, "accept");
        riderDoes(orderId, "pick-up");
    }
}
