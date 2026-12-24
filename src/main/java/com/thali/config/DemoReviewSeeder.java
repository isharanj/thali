package com.thali.config;

import com.thali.config.DemoReviews.DemoReview;
import com.thali.model.CartItem;
import com.thali.model.MenuItem;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.Payment;
import com.thali.model.PaymentMethod;
import com.thali.model.Restaurant;
import com.thali.model.Review;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.pattern.builder.OrderBuilder;
import com.thali.repository.MenuItemRepository;
import com.thali.repository.OrderRepository;
import com.thali.repository.PaymentRepository;
import com.thali.repository.RestaurantRepository;
import com.thali.repository.ReviewRepository;
import com.thali.repository.UserRepository;
import com.thali.service.PriceCalculator;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adds sample ratings to the demo restaurants. A review needs a delivered order, so this creates those too, spread over the past weeks,
 * plus one delivered order without a review for the demo customer, so the "rate your order" form can be tried straight away.
 * Runs after {@link DemoDataSeeder}, and separately from it, so demo databases made before reviews existed get them as well.
 * Safe to start repeatedly: if the first reviewer already exists, nothing is added.
 */
@Component
@Profile("demo")
@org.springframework.core.annotation.Order(2) // written out, because Order is also our own entity
public class DemoReviewSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoReviewSeeder.class);
    private static final String ADDRESS = "Flat 4, Rose Apartments, Pune 411001";

    private final UserRepository userRepository;
    private final RestaurantRepository restaurantRepository;
    private final MenuItemRepository menuItemRepository;
    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final ReviewRepository reviewRepository;
    private final PriceCalculator priceCalculator;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbc;

    public DemoReviewSeeder(UserRepository userRepository, RestaurantRepository restaurantRepository, MenuItemRepository menuItemRepository,
                            OrderRepository orderRepository, PaymentRepository paymentRepository, ReviewRepository reviewRepository,
                            PriceCalculator priceCalculator, PasswordEncoder passwordEncoder, JdbcTemplate jdbc) {
        this.userRepository = userRepository;
        this.restaurantRepository = restaurantRepository;
        this.menuItemRepository = menuItemRepository;
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.reviewRepository = reviewRepository;
        this.priceCalculator = priceCalculator;
        this.passwordEncoder = passwordEncoder;
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        User owner = userRepository.findByEmail(DemoDataSeeder.OWNER_EMAIL).orElse(null);
        if (owner == null || userRepository.existsByEmail(reviewerEmail(0))) {
            log.info("Demo reviews already present (or no demo restaurants), skipping");
            return;
        }
        Map<String, Restaurant> restaurants = restaurantRepository.findByOwnerIdOrderByCreatedAtDesc(owner.getId()).stream()
            .collect(Collectors.toMap(Restaurant::getName, Function.identity(), (newer, older) -> older));
        List<User> reviewers = createReviewers();

        int added = 0;
        for (DemoReview demo : DemoReviews.REVIEWS) {
            LocalDateTime placedAt = LocalDate.now().minusDays(2 + added % 27).atTime(12 + added % 9, 10 + added);
            Order order = deliveredOrder(reviewers.get(demo.reviewer()), restaurants.get(demo.restaurant()), demo.dish(), placedAt);
            if (order == null) {
                continue; // an older demo database without this restaurant or dish
            }
            restaurantRepository.addRating(order.getRestaurant().getId(), demo.rating());
            Review review = reviewRepository.save(
                new Review(order, order.getCustomer(), order.getRestaurant(), demo.rating(), demo.comment()));
            jdbc.update("UPDATE reviews SET created_at = ? WHERE id = ?", placedAt.plusHours(2), review.getId());
            added++;
        }
        userRepository.findByEmail(DemoDataSeeder.CUSTOMER_EMAIL).ifPresent(customer ->
            deliveredOrder(customer, restaurants.get("Biryani House"), "Hyderabadi Chicken Biryani", LocalDate.now().minusDays(1).atTime(20, 15)));
        log.info("Seeded {} demo reviews, and one delivered order for {} to rate", added, DemoDataSeeder.CUSTOMER_EMAIL);
    }

    /** Nobody can log in as these: the password is random and never shown. */
    private List<User> createReviewers() {
        String hash = passwordEncoder.encode(UUID.randomUUID().toString());
        return IntStream.range(0, DemoReviews.REVIEWERS.size())
            .mapToObj(i -> userRepository.save(new User(reviewerEmail(i), hash, DemoReviews.REVIEWERS.get(i), Role.CUSTOMER)))
            .toList();
    }

    private static String reviewerEmail(int reviewer) {
        return "reviewer" + (reviewer + 1) + "@demo.thali";
    }

    /** Two of one dish, paid in cash and delivered 45 minutes later. Null if the restaurant or dish does not exist. */
    private Order deliveredOrder(User customer, Restaurant restaurant, String dish, LocalDateTime placedAt) {
        MenuItem item = restaurant == null ? null : menuItemRepository.findMenuItems(restaurant.getId(), false).stream()
            .filter(candidate -> candidate.getName().equals(dish)).findFirst().orElse(null);
        if (item == null) {
            return null;
        }
        OrderBuilder builder = new OrderBuilder(customer, restaurant, ADDRESS).linesFrom(List.of(new CartItem(null, item, 2)));
        Order order = builder.pricedAs(priceCalculator.calculate(builder.subtotal(), restaurant.getDeliveryFee(), null), null).build();
        order.setStatus(OrderStatus.DELIVERED);
        orderRepository.save(order);

        Payment payment = new Payment(order, order.getTotalAmount(), PaymentMethod.CASH_ON_DELIVERY);
        payment.markPaid(null);
        paymentRepository.save(payment);

        // Plain SQL for the past dates: the entities always stamp "now" when they are created.
        jdbc.update("UPDATE orders SET created_at = ? WHERE id = ?", placedAt, order.getId());
        recordStep(order, null, OrderStatus.PLACED, placedAt);
        recordStep(order, OrderStatus.PLACED, OrderStatus.ACCEPTED, placedAt.plusMinutes(3));
        recordStep(order, OrderStatus.ACCEPTED, OrderStatus.PREPARING, placedAt.plusMinutes(6));
        recordStep(order, OrderStatus.PREPARING, OrderStatus.OUT_FOR_DELIVERY, placedAt.plusMinutes(25));
        recordStep(order, OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERED, placedAt.plusMinutes(45));
        return order;
    }

    private void recordStep(Order order, OrderStatus from, OrderStatus to, LocalDateTime at) {
        jdbc.update("INSERT INTO order_status_history (order_id, from_status, to_status, note, created_at) VALUES (?, ?, ?, 'Demo data', ?)",
            order.getId(), from == null ? null : from.name(), to.name(), at);
    }
}
