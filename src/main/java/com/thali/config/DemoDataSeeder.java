package com.thali.config;

import com.thali.config.DemoMenus.Dish;
import com.thali.config.DemoMenus.Menu;
import com.thali.config.DemoMenus.Place;
import com.thali.model.ApprovalStatus;
import com.thali.model.DeliveryPartnerProfile;
import com.thali.model.MenuCategory;
import com.thali.model.MenuItem;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.DeliveryPartnerProfileRepository;
import com.thali.repository.MenuCategoryRepository;
import com.thali.repository.MenuItemRepository;
import com.thali.repository.RestaurantRepository;
import com.thali.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fills an empty database with demo data: a customer, an owner and a delivery partner login, 10 approved restaurants and 80 menu items (see {@link DemoMenus}).
 * Only exists when the "demo" profile is active (SPRING_PROFILES_ACTIVE=demo), so production never gets these accounts.
 * There is no demo admin on purpose: these passwords are public, and an admin could change the whole site. The real admin comes from
 * ADMIN_EMAIL and ADMIN_PASSWORD (see {@link AdminAccountInitializer}).
 * Safe to start repeatedly: if the demo customer already exists, nothing is added.
 */
@Component
@Profile("demo")
@Order(1) // DemoReviewSeeder needs these restaurants
public class DemoDataSeeder implements ApplicationRunner {

    /** Public on purpose: these are throwaway demo accounts, documented in the README. */
    public static final String DEMO_PASSWORD = "Demo@1234";
    public static final String CUSTOMER_EMAIL = "customer@demo.thali";
    public static final String OWNER_EMAIL = "owner@demo.thali";
    public static final String PARTNER_EMAIL = "partner@demo.thali";

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final UserRepository userRepository;
    private final RestaurantRepository restaurantRepository;
    private final MenuCategoryRepository categoryRepository;
    private final MenuItemRepository menuItemRepository;
    private final DeliveryPartnerProfileRepository partnerProfileRepository;
    private final PasswordEncoder passwordEncoder;

    public DemoDataSeeder(UserRepository userRepository, RestaurantRepository restaurantRepository,
                          MenuCategoryRepository categoryRepository, MenuItemRepository menuItemRepository,
                          DeliveryPartnerProfileRepository partnerProfileRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.restaurantRepository = restaurantRepository;
        this.categoryRepository = categoryRepository;
        this.menuItemRepository = menuItemRepository;
        this.partnerProfileRepository = partnerProfileRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.existsByEmail(CUSTOMER_EMAIL)) {
            log.info("Demo data already present, skipping");
            return;
        }

        String hash = passwordEncoder.encode(DEMO_PASSWORD);
        userRepository.save(new User(CUSTOMER_EMAIL, hash, "Demo Customer", Role.CUSTOMER));
        User owner = userRepository.save(new User(OWNER_EMAIL, hash, "Demo Owner", Role.RESTAURANT_OWNER));
        User partner = userRepository.save(new User(PARTNER_EMAIL, hash, "Demo Rider", Role.DELIVERY_PARTNER));

        DeliveryPartnerProfile profile = new DeliveryPartnerProfile(partner);
        profile.update(new BigDecimal("18.5204"), new BigDecimal("73.8567"), true, LocalDateTime.now());
        partnerProfileRepository.save(profile);

        int items = 0;
        for (Place place : DemoMenus.PLACES) {
            Restaurant restaurant = new Restaurant(owner, place.name(), place.address(), "Pune");
            restaurant.setCuisine(place.cuisine());
            restaurant.setDescription(place.description());
            restaurant.setPhone(place.phone());
            restaurant.setDeliveryFee(new BigDecimal(place.deliveryFee()));
            restaurant.setMinOrderAmount(new BigDecimal(place.minOrder()));
            restaurant.setLatitude(new BigDecimal(place.latitude()));
            restaurant.setLongitude(new BigDecimal(place.longitude()));
            restaurant.setImageUrl("/images/covers/" + place.cover() + ".jpg");
            restaurant.setApprovalStatus(ApprovalStatus.APPROVED);
            restaurant = restaurantRepository.save(restaurant);

            int sortOrder = 0;
            for (Menu menu : place.menus()) {
                MenuCategory category = categoryRepository.save(new MenuCategory(restaurant, menu.category(), sortOrder++));
                for (Dish dish : menu.dishes()) {
                    MenuItem item = new MenuItem(category, dish.name(), new BigDecimal(dish.price()));
                    item.setDescription(dish.description());
                    item.setVegetarian(dish.vegetarian());
                    item.setImageUrl("/images/food/" + dish.photo() + ".jpg");
                    menuItemRepository.save(item);
                    items++;
                }
            }
        }
        log.info("Seeded demo data: 3 logins, {} restaurants, {} menu items (password {})", DemoMenus.PLACES.size(), items, DEMO_PASSWORD);
    }
}
