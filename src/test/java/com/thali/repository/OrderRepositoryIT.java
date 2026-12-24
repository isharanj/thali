package com.thali.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.thali.model.MenuCategory;
import com.thali.model.MenuItem;
import com.thali.model.Order;
import com.thali.model.OrderItem;
import com.thali.model.OrderStatus;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.support.AbstractIntegrationTest;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Proves the Flyway schema and the JPA mappings agree (the app would not start otherwise,
 * because of ddl-auto=validate) and that an order keeps the price it was placed at.
 */
@Transactional
class OrderRepositoryIT extends AbstractIntegrationTest {

    @Autowired UserRepository users;
    @Autowired RestaurantRepository restaurants;
    @Autowired MenuCategoryRepository categories;
    @Autowired MenuItemRepository menuItems;
    @Autowired OrderRepository orders;
    @Autowired EntityManager entityManager;

    @Test
    void orderItemKeepsPriceFromTheMomentOfOrdering() {
        User customer = users.save(new User("asha@example.com", "hash", "Asha", Role.CUSTOMER));
        User owner = users.save(new User("owner@example.com", "hash", "Ravi", Role.RESTAURANT_OWNER));
        Restaurant restaurant = restaurants.save(new Restaurant(owner, "Spice Hub", "12 MG Road", "Pune"));
        MenuCategory category = categories.save(new MenuCategory(restaurant, "Mains", 1));
        MenuItem paneer = menuItems.save(new MenuItem(category, "Paneer Tikka", new BigDecimal("100.00")));

        Order order = new Order(customer, restaurant, "Home, 4 FC Road, Pune");
        order.addItem(new OrderItem(order, paneer, 2));
        order.setSubtotal(new BigDecimal("200.00"));
        order.setTotalAmount(new BigDecimal("200.00"));
        Long orderId = orders.save(order).getId();

        paneer.setPrice(new BigDecimal("150.00"));
        entityManager.flush();
        entityManager.clear();

        Order reloaded = orders.findById(orderId).orElseThrow();
        OrderItem line = reloaded.getItems().get(0);
        assertThat(line.getUnitPrice()).isEqualByComparingTo("100.00");
        assertThat(line.getLineTotal()).isEqualByComparingTo("200.00");
        assertThat(menuItems.findById(paneer.getId()).orElseThrow().getPrice()).isEqualByComparingTo("150.00");
    }

    @Test
    void findsOrdersByRestaurantAndStatus() {
        User customer = users.save(new User("b@example.com", "hash", "Bela", Role.CUSTOMER));
        User owner = users.save(new User("o2@example.com", "hash", "Om", Role.RESTAURANT_OWNER));
        Restaurant restaurant = restaurants.save(new Restaurant(owner, "Dosa Corner", "5 Hill St", "Pune"));
        orders.save(new Order(customer, restaurant, "Somewhere, Pune"));

        List<Order> placed = orders.findByRestaurantIdAndStatusOrderByCreatedAtDesc(restaurant.getId(), OrderStatus.PLACED);
        List<Order> delivered = orders.findByRestaurantIdAndStatusOrderByCreatedAtDesc(restaurant.getId(), OrderStatus.DELIVERED);

        assertThat(placed).hasSize(1);
        assertThat(delivered).isEmpty();
    }
}
