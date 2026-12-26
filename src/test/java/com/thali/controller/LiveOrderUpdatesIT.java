package com.thali.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thali.model.ApprovalStatus;
import com.thali.model.DeliveryAssignment;
import com.thali.model.DeliveryStatus;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.DeliveryAssignmentRepository;
import com.thali.repository.OrderRepository;
import com.thali.repository.RestaurantRepository;
import com.thali.repository.UserRepository;
import com.thali.security.JwtService;
import com.thali.support.AbstractIntegrationTest;
import java.lang.reflect.Type;
import java.net.URI;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/**
 * The real thing: a live STOMP client talks to the running server over a real WebSocket. The earlier tests (interceptor,
 * observer) check the parts; this one checks they are wired together: a status change made through the REST API reaches
 * a listening browser, and the access rules hold on a real connection.
 *
 * Because a status change must COMMIT for the push to happen, this test cannot roll back like the others. It creates
 * its own data and deletes everything in @AfterEach so other tests are not affected.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LiveOrderUpdatesIT extends AbstractIntegrationTest {

    private static final long WAIT_SECONDS = 5;

    @LocalServerPort int port;
    @Autowired TestRestTemplate rest;
    @Autowired JwtService jwtService;
    @Autowired UserRepository userRepository;
    @Autowired RestaurantRepository restaurantRepository;
    @Autowired OrderRepository orderRepository;
    @Autowired DeliveryAssignmentRepository assignmentRepository;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired JdbcTemplate jdbc;
    @Autowired SimpMessagingTemplate messaging;

    private User customer;
    private User otherCustomer;
    private User owner;
    private long orderId;
    private WebSocketStompClient stompClient;

    /** One connected (or refused) browser, with what it received. */
    private static final class Browser {
        final CompletableFuture<StompSession> connected = new CompletableFuture<>();
        final BlockingQueue<String> errors = new LinkedBlockingQueue<>();
        final BlockingQueue<Map<String, Object>> updates = new LinkedBlockingQueue<>();
    }

    @BeforeEach
    void setUp() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            customer = userRepository.save(new User("live-customer@example.com", "x", "Live Customer", Role.CUSTOMER));
            otherCustomer = userRepository.save(new User("live-other@example.com", "x", "Other Customer", Role.CUSTOMER));
            owner = userRepository.save(new User("live-owner@example.com", "x", "Live Owner", Role.RESTAURANT_OWNER));
            Restaurant restaurant = new Restaurant(owner, "Live Kitchen", "1 Main Street", "Pune");
            restaurant.setApprovalStatus(ApprovalStatus.APPROVED);
            restaurant = restaurantRepository.save(restaurant);
            orderId = orderRepository.save(new Order(customer, restaurant, "4 FC Road, Pune")).getId();
        });
        stompClient = new WebSocketStompClient(new StandardWebSocketClient());
        stompClient.setMessageConverter(new MappingJackson2MessageConverter());
    }

    @AfterEach
    void cleanUp() {
        if (stompClient != null) {
            stompClient.stop();
        }
        for (String table : new String[] {"payment_webhook_events", "coupon_redemptions", "payments", "order_status_history",
            "delivery_assignments", "order_items", "orders", "cart_items", "carts", "menu_items", "menu_categories", "restaurants",
            "addresses", "users"}) {
            jdbc.update("DELETE FROM " + table);
        }
    }

    private String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user.getEmail(), user.getRole());
    }

    private Browser open(String authorizationHeader) {
        Browser browser = new Browser();
        StompHeaders connectHeaders = new StompHeaders();
        if (authorizationHeader != null) {
            connectHeaders.add("Authorization", authorizationHeader);
        }
        stompClient.connectAsync("ws://localhost:" + port + "/ws", new WebSocketHttpHeaders(), connectHeaders, new StompSessionHandlerAdapter() {
            @Override
            public void afterConnected(StompSession session, StompHeaders headers) {
                browser.connected.complete(session);
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                browser.errors.add(String.valueOf(headers.getFirst("message")));   // the server's ERROR frame
            }

            @Override
            public void handleTransportError(StompSession session, Throwable exception) {
                browser.errors.add("transport: " + exception);
            }
        });
        return browser;
    }

    /**
     * Subscribes and waits until the subscription really works, so a later status change cannot race it. Spring's simple broker
     * does not confirm subscriptions (no RECEIPT frames), so the server sends test messages until the first one arrives.
     */
    private void listenTo(Browser browser, long order) throws Exception {
        listenTo(browser, "/topic/orders/" + order);
    }

    private void listenTo(Browser browser, String topic) throws Exception {
        StompSession session = browser.connected.get(WAIT_SECONDS, TimeUnit.SECONDS);
        CompletableFuture<Void> confirmed = new CompletableFuture<>();
        session.subscribe(topic, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Map.class;
            }

            @Override
            @SuppressWarnings("unchecked")
            public void handleFrame(StompHeaders headers, Object payload) {
                Map<String, Object> message = (Map<String, Object>) payload;
                if (message.containsKey("probe")) {
                    confirmed.complete(null);
                } else {
                    browser.updates.add(message);
                }
            }
        });
        for (int attempt = 0; attempt < WAIT_SECONDS * 10 && !confirmed.isDone(); attempt++) {
            messaging.convertAndSend(topic, Map.<String, Object>of("probe", true));
            Thread.sleep(100);
        }
        assertThat(confirmed).as("the subscription works").isDone();
    }

    private ResponseEntity<String> ownerAcceptsTheOrder() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", bearer(owner));
        headers.setContentType(MediaType.APPLICATION_JSON);
        return rest.exchange("/api/owner/orders/" + orderId + "/accept", HttpMethod.POST, new HttpEntity<>("{}", headers), String.class);
    }

    // ---------------------------------------------------------------- the push reaches the customer

    @Test
    void aStatusChangeMadeThroughTheApiIsPushedToTheCustomerWatchingTheOrder() throws Exception {
        Browser browser = open(bearer(customer));
        listenTo(browser, orderId);

        assertThat(ownerAcceptsTheOrder().getStatusCode().is2xxSuccessful()).isTrue();

        Map<String, Object> update = browser.updates.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        assertThat(update).as("a live update").isNotNull();
        assertThat(update.get("orderId")).isEqualTo((int) orderId);
        assertThat(update.get("status")).isEqualTo("ACCEPTED");
        assertThat(update.get("previousStatus")).isEqualTo("PLACED");
        assertThat(update).doesNotContainKeys("customerEmail", "deliveryAddress", "restaurantOwnerEmail"); // nothing personal in the push
    }

    @Test
    void theRestaurantOwnerCanWatchTheOrderToo() throws Exception {
        Browser ownerBrowser = open(bearer(owner));
        listenTo(ownerBrowser, orderId);

        assertThat(ownerAcceptsTheOrder().getStatusCode().is2xxSuccessful()).isTrue();

        assertThat(ownerBrowser.updates.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isNotNull();
    }

    @Test
    void aRefusedChangeIsNotPushedBecauseNothingCommitted() throws Exception {
        Browser browser = open(bearer(customer));
        listenTo(browser, orderId);
        assertThat(ownerAcceptsTheOrder().getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(browser.updates.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isNotNull();

        assertThat(ownerAcceptsTheOrder().getStatusCode().value()).isEqualTo(409); // accepting twice is refused

        assertThat(browser.updates.poll(1, TimeUnit.SECONDS)).as("no second update").isNull();
        assertThat(orderRepository.findById(orderId).orElseThrow().getStatus()).isEqualTo(OrderStatus.ACCEPTED);
    }

    // ---------------------------------------------------------------- the rider's position

    /** The order is on its way with this rider. */
    private User riderOnTheWay() {
        return new TransactionTemplate(transactionManager).execute(status -> {
            User rider = userRepository.save(new User("live-rider@example.com", "x", "Live Rider", Role.DELIVERY_PARTNER));
            Order order = orderRepository.findById(orderId).orElseThrow();
            order.setStatus(OrderStatus.OUT_FOR_DELIVERY);
            DeliveryAssignment assignment = new DeliveryAssignment(order, rider);
            assignment.setStatus(DeliveryStatus.PICKED_UP);
            assignmentRepository.save(assignment);
            return rider;
        });
    }

    @Test
    void theCustomerFollowsTheRiderLive() throws Exception {
        User rider = riderOnTheWay();
        Browser browser = open(bearer(customer));
        listenTo(browser, "/topic/orders/" + orderId + "/rider");

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", bearer(rider));
        headers.setContentType(MediaType.APPLICATION_JSON);
        assertThat(rest.exchange("/api/delivery/orders/" + orderId + "/position", HttpMethod.PUT,
            new HttpEntity<>("{\"latitude\":18.5204,\"longitude\":73.8567}", headers), String.class).getStatusCode().value()).isEqualTo(204);

        Map<String, Object> position = browser.updates.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        assertThat(position).as("a live position").isNotNull().containsOnlyKeys("latitude", "longitude", "at");
        assertThat(position.get("latitude")).isEqualTo(18.5204);
        assertThat(position.get("at")).as("a date the browser can read, not a list of numbers").isInstanceOf(String.class);
    }

    @Test
    void theRestaurantOwnerCannotFollowTheRider() throws Exception {
        Browser ownerBrowser = open(bearer(owner));
        StompSession session = ownerBrowser.connected.get(WAIT_SECONDS, TimeUnit.SECONDS);

        session.subscribe("/topic/orders/" + orderId + "/rider", new StompSessionHandlerAdapter() { });

        assertThat(ownerBrowser.errors.poll(WAIT_SECONDS, TimeUnit.SECONDS)).as("the server's ERROR frame").isNotNull();
    }

    // ---------------------------------------------------------------- the rules hold on a real connection

    @Test
    void connectingWithoutATokenIsRefused() {
        Browser browser = open(null);

        assertThatThrownBy(() -> browser.connected.get(3, TimeUnit.SECONDS))
            .isInstanceOfAny(TimeoutException.class, java.util.concurrent.ExecutionException.class);
        assertThat(browser.connected.isDone() && !browser.connected.isCompletedExceptionally()).isFalse();
    }

    @Test
    void connectingWithAForgedTokenIsRefused() {
        String forged = "Bearer " + new JwtService("another-secret-another-secret-another-1", 60).generateToken(customer.getEmail(), Role.CUSTOMER);
        Browser browser = open(forged);

        assertThatThrownBy(() -> browser.connected.get(3, TimeUnit.SECONDS))
            .isInstanceOfAny(TimeoutException.class, java.util.concurrent.ExecutionException.class);
    }

    @Test
    void anotherCustomerCannotListenToMyOrder() throws Exception {
        Browser stranger = open(bearer(otherCustomer));
        StompSession session = stranger.connected.get(WAIT_SECONDS, TimeUnit.SECONDS);   // logging in is fine...
        session.subscribe("/topic/orders/" + orderId, new StompFrameHandler() {         // ...listening to someone else's order is not
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Map.class;
            }

            @Override
            @SuppressWarnings("unchecked")
            public void handleFrame(StompHeaders headers, Object payload) {
                stranger.updates.add((Map<String, Object>) payload);
            }
        });

        assertThat(stranger.errors.poll(WAIT_SECONDS, TimeUnit.SECONDS)).as("the server's ERROR frame").isNotNull();
        assertThat(ownerAcceptsTheOrder().getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(stranger.updates.poll(1, TimeUnit.SECONDS)).as("the stranger learns nothing").isNull();
    }

    /**
     * Opens a WebSocket the way it arrives on a hosting platform: the browser uses https://thali.example, the platform's proxy
     * talks plain http to the app and passes the original address on in the X-Forwarded headers.
     */
    private WebSocketSession openThroughProxy(String origin) throws Exception {
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.setOrigin(origin);
        headers.add("X-Forwarded-Proto", "https");
        headers.add("X-Forwarded-Host", "thali.example");
        return new StandardWebSocketClient().execute(new TextWebSocketHandler(), headers, URI.create("ws://localhost:" + port + "/ws"))
            .get(WAIT_SECONDS, TimeUnit.SECONDS);
    }

    @Test
    void liveUpdatesConnectBehindAnHttpsProxy() throws Exception {
        try (WebSocketSession session = openThroughProxy("https://thali.example")) {
            assertThat(session.isOpen()).isTrue();
        }
    }

    @Test
    void anotherWebsiteCannotOpenAConnection() {
        assertThatThrownBy(() -> openThroughProxy("https://evil.example")).isInstanceOf(ExecutionException.class);
    }

    @Test
    void aBrowserCannotSendMessagesToTheServer() throws Exception {
        Browser browser = open(bearer(customer));
        StompSession session = browser.connected.get(WAIT_SECONDS, TimeUnit.SECONDS);

        session.send("/topic/orders/" + orderId, "{\"status\":\"DELIVERED\"}");

        assertThat(browser.errors.poll(WAIT_SECONDS, TimeUnit.SECONDS)).as("the server's ERROR frame").isNotNull();
        assertThat(orderRepository.findById(orderId).orElseThrow().getStatus()).isEqualTo(OrderStatus.PLACED);
    }
}
