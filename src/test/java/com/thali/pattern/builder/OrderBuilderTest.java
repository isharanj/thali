package com.thali.pattern.builder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thali.dto.PriceBreakdown;
import com.thali.model.Cart;
import com.thali.model.CartItem;
import com.thali.model.MenuCategory;
import com.thali.model.MenuItem;
import com.thali.model.Order;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OrderBuilderTest {

    private User customer;
    private Restaurant restaurant;
    private Cart cart;
    private MenuItem paneer;
    private MenuItem naan;

    @BeforeEach
    void setUp() {
        User owner = new User("owner@example.com", "hash", "Owner", Role.RESTAURANT_OWNER);
        customer = new User("asha@example.com", "hash", "Asha", Role.CUSTOMER);
        restaurant = new Restaurant(owner, "Spice Hub", "12 MG Road", "Pune");
        MenuCategory category = new MenuCategory(restaurant, "Mains", 0);
        paneer = new MenuItem(category, "Paneer Tikka", new BigDecimal("180.00"));
        naan = new MenuItem(category, "Naan", new BigDecimal("40.00"));
        cart = new Cart(customer);
    }

    private static PriceBreakdown bill(String subtotal, String total) {
        return new PriceBreakdown(new BigDecimal(subtotal), "WELCOME10", new BigDecimal("40.00"), new BigDecimal("360.00"),
            new BigDecimal("30.00"), BigDecimal.ZERO, new BigDecimal("30.00"), new BigDecimal("390.00"),
            new BigDecimal("0.05"), new BigDecimal("19.50"), new BigDecimal(total));
    }

    private List<CartItem> twoPaneerAndANaan() {
        return List.of(new CartItem(cart, paneer, 2), new CartItem(cart, naan, 1));
    }

    @Test
    void buildsAFullyPricedOrderWithLinesCopiedFromTheCart() {
        Order order = new OrderBuilder(customer, restaurant, "Home, 4 FC Road, Pune")
            .notes("  Extra spicy  ")
            .linesFrom(twoPaneerAndANaan())
            .pricedAs(bill("400.00", "409.50"), null)
            .build();

        assertThat(order.getCustomer()).isSameAs(customer);
        assertThat(order.getRestaurant()).isSameAs(restaurant);
        assertThat(order.getDeliveryAddressSnapshot()).isEqualTo("Home, 4 FC Road, Pune");
        assertThat(order.getNotes()).isEqualTo("Extra spicy");
        assertThat(order.getItems()).hasSize(2);
        assertThat(order.getItems().get(0).getItemName()).isEqualTo("Paneer Tikka");
        assertThat(order.getItems().get(0).getLineTotal()).isEqualByComparingTo("360.00");
        assertThat(order.getSubtotal()).isEqualByComparingTo("400.00");
        assertThat(order.getDiscountAmount()).isEqualByComparingTo("40.00");
        assertThat(order.getGstAmount()).isEqualByComparingTo("19.50");
        assertThat(order.getTotalAmount()).isEqualByComparingTo("409.50");
        assertThat(order.getCouponCode()).isEqualTo("WELCOME10");
    }

    @Test
    void subtotalIsTheSumOfTheLinesAddedSoFar() {
        OrderBuilder builder = new OrderBuilder(customer, restaurant, "Home").linesFrom(twoPaneerAndANaan());

        assertThat(builder.subtotal()).isEqualByComparingTo("400.00");
    }

    @Test
    void blankNotesAreStoredAsNothing() {
        Order order = new OrderBuilder(customer, restaurant, "Home")
            .notes("   ")
            .linesFrom(twoPaneerAndANaan())
            .pricedAs(bill("400.00", "409.50"), null)
            .build();

        assertThat(order.getNotes()).isNull();
    }

    @Test
    void refusesToBuildAnOrderThatWasNeverPriced() {
        OrderBuilder builder = new OrderBuilder(customer, restaurant, "Home").linesFrom(twoPaneerAndANaan());

        assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class).hasMessageContaining("pricedAs");
    }

    @Test
    void refusesToBuildAnOrderWithoutLines() {
        OrderBuilder builder = new OrderBuilder(customer, restaurant, "Home").pricedAs(bill("0.00", "0.00"), null);

        assertThatThrownBy(builder::build).isInstanceOf(IllegalStateException.class).hasMessageContaining("line");
    }
}
