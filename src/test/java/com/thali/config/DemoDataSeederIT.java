package com.thali.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.thali.dto.DemoAccountResponse;
import com.thali.dto.LoginRequest;
import com.thali.model.ApprovalStatus;
import com.thali.model.Coupon;
import com.thali.model.OrderStatus;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.AddressRepository;
import com.thali.repository.CouponRepository;
import com.thali.repository.MenuItemRepository;
import com.thali.repository.OrderRepository;
import com.thali.repository.RestaurantRepository;
import com.thali.repository.ReviewRepository;
import com.thali.repository.UserRepository;
import com.thali.service.AuthService;
import com.thali.service.DemoAccountService;
import com.thali.support.AbstractIntegrationTest;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

/**
 * Starts the whole app with the "demo" profile and checks the seeder ran, and that running it again adds nothing.
 * The database is shared by all integration tests, so the demo rows are removed afterwards (other tests count restaurants).
 */
@ActiveProfiles("demo")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DemoDataSeederIT extends AbstractIntegrationTest {

    @Autowired DemoDataSeeder seeder;
    @Autowired DemoReviewSeeder reviewSeeder;
    @Autowired DemoOfferSeeder offerSeeder;
    @Autowired DemoAddressSeeder addressSeeder;
    @Autowired AddressRepository addresses;
    @Autowired CouponRepository coupons;
    @Autowired ReviewRepository reviews;
    @Autowired OrderRepository orders;
    @Autowired UserRepository users;
    @Autowired RestaurantRepository restaurants;
    @Autowired MenuItemRepository menuItems;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired AuthService authService;
    @Autowired DemoAccountService demoAccounts;
    @Autowired JdbcTemplate jdbc;

    @AfterAll
    void removeDemoData() {
        String demoOrders = "(SELECT o.id FROM orders o JOIN users u ON u.id = o.customer_id WHERE u.email LIKE '%@demo.thali')";
        for (String table : List.of("reviews", "payments", "order_items", "order_status_history")) {
            jdbc.update("DELETE FROM " + table + " WHERE order_id IN " + demoOrders);
        }
        jdbc.update("DELETE FROM coupons WHERE code IN ('THALI50', 'SHIPFREE', 'FLAT75')");
        jdbc.update("DELETE o FROM orders o JOIN users u ON u.id = o.customer_id WHERE u.email LIKE '%@demo.thali'");
        jdbc.update("DELETE mi FROM menu_items mi JOIN menu_categories c ON c.id = mi.category_id JOIN restaurants r ON r.id = c.restaurant_id JOIN users u ON u.id = r.owner_id WHERE u.email LIKE '%@demo.thali'");
        jdbc.update("DELETE c FROM menu_categories c JOIN restaurants r ON r.id = c.restaurant_id JOIN users u ON u.id = r.owner_id WHERE u.email LIKE '%@demo.thali'");
        jdbc.update("DELETE r FROM restaurants r JOIN users u ON u.id = r.owner_id WHERE u.email LIKE '%@demo.thali'");
        jdbc.update("DELETE p FROM delivery_partner_profiles p JOIN users u ON u.id = p.user_id WHERE u.email LIKE '%@demo.thali'");
        jdbc.update("DELETE a FROM addresses a JOIN users u ON u.id = a.user_id WHERE u.email LIKE '%@demo.thali'");
        jdbc.update("DELETE FROM users WHERE email LIKE '%@demo.thali'");
    }

    @Test
    void createsTheDemoLoginsWithTheDocumentedPassword() {
        assertRole(DemoDataSeeder.CUSTOMER_EMAIL, Role.CUSTOMER);
        assertRole(DemoDataSeeder.OWNER_EMAIL, Role.RESTAURANT_OWNER);
        assertRole(DemoDataSeeder.PARTNER_EMAIL, Role.DELIVERY_PARTNER);
    }

    /** What a click on one of the login page's demo buttons does. */
    @Test
    void everyDemoButtonLogsInWithItsOwnRole() {
        assertThat(demoAccounts.list()).hasSize(3);
        for (DemoAccountResponse account : demoAccounts.list()) {
            assertThat(authService.login(new LoginRequest(account.email(), account.password())).user().role()).isEqualTo(account.role());
        }
    }

    /** The demo passwords are in the README, so a demo admin would let any visitor manage the site. */
    @Test
    void createsNoAdminWithAPublicPassword() {
        assertThat(users.findAll()).filteredOn(user -> user.getRole() == Role.ADMIN)
            .noneMatch(admin -> passwordEncoder.matches(DemoDataSeeder.DEMO_PASSWORD, admin.getPasswordHash()));
        assertThat(users.existsByEmail("admin@demo.thali")).isFalse();
    }

    @Test
    void createsTenApprovedRestaurantsWithEightyMenuItems() {
        User owner = users.findByEmail(DemoDataSeeder.OWNER_EMAIL).orElseThrow();
        List<Restaurant> demo = restaurants.findByOwnerIdOrderByCreatedAtDesc(owner.getId());

        assertThat(demo).hasSize(10).allMatch(r -> r.getApprovalStatus() == ApprovalStatus.APPROVED);
        long items = demo.stream().mapToLong(r -> menuItems.findMenuItems(r.getId(), false).size()).sum();
        assertThat(items).isEqualTo(80);
    }

    @Test
    void runningTwiceDoesNotDuplicateAnything() {
        User owner = users.findByEmail(DemoDataSeeder.OWNER_EMAIL).orElseThrow();

        seeder.run(null);

        assertThat(restaurants.findByOwnerIdOrderByCreatedAtDesc(owner.getId())).hasSize(10);
    }

    @Test
    void everyRestaurantsRatingMatchesItsReviews() {
        assertThat(reviews.count()).isEqualTo(DemoReviews.REVIEWS.size());
        Integer wrong = jdbc.queryForObject("""
            SELECT COUNT(*) FROM restaurants r
            WHERE r.rating_count <> (SELECT COUNT(*) FROM reviews v WHERE v.restaurant_id = r.id)
               OR NOT (r.rating_average <=> (SELECT ROUND(AVG(v.rating), 1) FROM reviews v WHERE v.restaurant_id = r.id))""", Integer.class);
        assertThat(wrong).isZero();
    }

    @Test
    void theDemoCustomerHasOneDeliveredOrderLeftToRate() {
        User customer = users.findByEmail(DemoDataSeeder.CUSTOMER_EMAIL).orElseThrow();

        assertThat(orders.findByCustomerIdOrderByCreatedAtDesc(customer.getId())).singleElement().satisfies(order -> {
            assertThat(order.getStatus()).isEqualTo(OrderStatus.DELIVERED);
            assertThat(reviews.existsByOrderId(order.getId())).isFalse();
        });
    }

    @Test
    void threePublicOffersAreRunningAndSeedingTwiceAddsNoMore() {
        offerSeeder.run(null);

        assertThat(coupons.findPublicOffers(LocalDateTime.now(), OrderStatus.CANCELLED)).extracting(Coupon::getCode)
            .containsExactly("THALI50", "SHIPFREE", "FLAT75");
    }

    /** The live map needs a house to ride to. */
    @Test
    void theDemoCustomerHasOneAddressWithAMapPositionAlsoAfterSeedingTwice() {
        addressSeeder.run(null);

        User customer = users.findByEmail(DemoDataSeeder.CUSTOMER_EMAIL).orElseThrow();
        assertThat(addresses.findByUserId(customer.getId())).singleElement().satisfies(home -> {
            assertThat(home.isDefaultAddress()).isTrue();
            assertThat(home.getLatitude()).isNotNull();
            assertThat(home.getLongitude()).isNotNull();
        });
    }

    @Test
    void seedingReviewsTwiceDoesNotDuplicateThem() {
        reviewSeeder.run(null);

        assertThat(reviews.count()).isEqualTo(DemoReviews.REVIEWS.size());
    }

    private void assertRole(String email, Role role) {
        User user = users.findByEmail(email).orElseThrow();
        assertThat(user.getRole()).isEqualTo(role);
        assertThat(passwordEncoder.matches(DemoDataSeeder.DEMO_PASSWORD, user.getPasswordHash())).isTrue();
    }
}
