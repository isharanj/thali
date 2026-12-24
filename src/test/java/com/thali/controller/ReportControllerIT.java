package com.thali.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thali.model.ApprovalStatus;
import com.thali.model.DeliveryAssignment;
import com.thali.model.DeliveryStatus;
import com.thali.model.MenuItem;
import com.thali.model.Order;
import com.thali.model.OrderItem;
import com.thali.model.OrderStatus;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.support.AbstractApiIT;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs the real report SQL against MySQL. Orders are dated by overwriting created_at (it is not settable through JPA),
 * and every request names its dates, so the expected numbers never depend on today's date.
 *
 * <pre>
 * Restaurant 1 (owner): 10 Mar 12:15 delivered 100.00 (2 x Paneer, 40 min)   12:45 delivered 50.00 (1 x Paneer, 20 min)
 *                       11 Mar 13:00 CANCELLED 999.00                          12 Mar 19:05 delivered 70.00 (1 x Naan)
 *                       12 Mar 23:30 PLACED 30.00                              13 Mar 12:00 delivered 500.00 (outside the window)
 * Restaurant 2 (same owner): 11 Mar 18:00 delivered 40.00 (1 x Dosa)
 * Restaurant 3 (other owner): 10 Mar 12:00 delivered 1000.00
 * </pre>
 */
@AutoConfigureMockMvc
@Transactional
class ReportControllerIT extends AbstractApiIT {

    private static final String WINDOW = "from=2026-03-10&to=2026-03-12";

    @Autowired JdbcTemplate jdbc;

    private User customer;
    private User owner;
    private User otherOwner;
    private User admin;
    private User partner;
    private Restaurant first;
    private Restaurant second;
    private Restaurant third;
    private MenuItem paneer;
    private MenuItem naan;
    private MenuItem dosa;

    @BeforeEach
    void setUp() {
        customer = createUser("customer@example.com", Role.CUSTOMER);
        owner = createUser("owner@example.com", Role.RESTAURANT_OWNER);
        otherOwner = createUser("other-owner@example.com", Role.RESTAURANT_OWNER);
        admin = createUser("admin@example.com", Role.ADMIN);
        partner = createUser("partner@example.com", Role.DELIVERY_PARTNER);
        first = createRestaurant(owner, "Spice Hub", "Pune", ApprovalStatus.APPROVED);
        second = createRestaurant(owner, "Dosa Corner", "Pune", ApprovalStatus.APPROVED);
        third = createRestaurant(otherOwner, "Rival Kitchen", "Pune", ApprovalStatus.APPROVED);
        paneer = createItem(createCategory(first, "Mains"), "Paneer Tikka", "50.00", true, true);
        naan = createItem(createCategory(first, "Breads"), "Naan", "70.00", true, true);
        dosa = createItem(createCategory(second, "Dosas"), "Dosa", "40.00", true, true);
        MenuItem rival = createItem(createCategory(third, "Mains"), "Thali", "1000.00", true, true);

        order(first, "2026-03-10T12:15:00", OrderStatus.DELIVERED, "100.00", paneer, 2, 40, 15);
        order(first, "2026-03-10T12:45:00", OrderStatus.DELIVERED, "50.00", paneer, 1, 20, 10);
        order(first, "2026-03-11T13:00:00", OrderStatus.CANCELLED, "999.00", paneer, 1, 0, 0);
        order(first, "2026-03-12T19:05:00", OrderStatus.DELIVERED, "70.00", naan, 1, 0, 0);
        order(first, "2026-03-12T23:30:00", OrderStatus.PLACED, "30.00", paneer, 1, 0, 0);
        order(first, "2026-03-13T12:00:00", OrderStatus.DELIVERED, "500.00", paneer, 1, 0, 0);
        order(second, "2026-03-11T18:00:00", OrderStatus.DELIVERED, "40.00", dosa, 1, 0, 0);
        order(third, "2026-03-10T12:00:00", OrderStatus.DELIVERED, "1000.00", rival, 1, 0, 0);
    }

    /**
     * @param minutesToDeliver     when above 0, a finished delivery assignment is added, delivered this many minutes after the order was placed
     * @param minutesPickedUpAfter  minutes after placing at which the partner picked the order up
     */
    private void order(Restaurant restaurant, String placedAt, OrderStatus status, String total, MenuItem item, int quantity,
                       int minutesToDeliver, int minutesPickedUpAfter) {
        LocalDateTime placed = LocalDateTime.parse(placedAt);
        Order order = createOrder(customer, restaurant, status);
        order.setTotalAmount(new BigDecimal(total));
        order.addItem(new OrderItem(order, item, quantity));
        orderRepository.save(order);
        jdbc.update("UPDATE orders SET created_at = ? WHERE id = ?", Timestamp.valueOf(placed), order.getId());

        if (minutesToDeliver > 0) {
            DeliveryAssignment assignment = new DeliveryAssignment(order, partner);
            assignment.setStatus(DeliveryStatus.DELIVERED);
            assignment.setPickedUpAt(placed.plusMinutes(minutesPickedUpAfter));
            assignment.setDeliveredAt(placed.plusMinutes(minutesToDeliver));
            deliveryAssignmentRepository.save(assignment);
        }
    }

    @Test
    void ownerSeesRevenuePerDayAcrossTheirRestaurantsOnly() throws Exception {
        doGet("/api/owner/reports?" + WINDOW, owner)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalRevenue").value(260.0))      // 150 + 40 + 70; no cancelled, no placed, no outside the window, no rival
            .andExpect(jsonPath("$.deliveredOrders").value(4))
            .andExpect(jsonPath("$.revenuePerDay", hasSize(3)))
            .andExpect(jsonPath("$.revenuePerDay[0].date").value("2026-03-10"))
            .andExpect(jsonPath("$.revenuePerDay[0].revenue").value(150.0))
            .andExpect(jsonPath("$.revenuePerDay[0].orders").value(2))
            .andExpect(jsonPath("$.revenuePerDay[1].revenue").value(40.0))
            .andExpect(jsonPath("$.revenuePerDay[2].revenue").value(70.0));
    }

    @Test
    void ownerCanFilterToOneRestaurant() throws Exception {
        doGet("/api/owner/reports?" + WINDOW + "&restaurantId=" + first.getId(), owner)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalRevenue").value(220.0))
            .andExpect(jsonPath("$.restaurantId").value(first.getId()));
    }

    @Test
    void topDishesAreRankedByPortionsSold() throws Exception {
        doGet("/api/owner/reports?" + WINDOW, owner)
            .andExpect(jsonPath("$.topDishes[0].name").value("Paneer Tikka"))
            .andExpect(jsonPath("$.topDishes[0].quantity").value(3))      // 2 + 1, the cancelled one does not count
            .andExpect(jsonPath("$.topDishes[0].revenue").value(150.0))
            .andExpect(jsonPath("$.topDishes[1].name").value("Naan"))     // 1 portion each: the higher revenue (70 vs 40) ranks first
            .andExpect(jsonPath("$.topDishes[2].name").value("Dosa"))
            .andExpect(jsonPath("$.topDishes", hasSize(3)));
    }

    @Test
    void busiestHoursCountEveryOrderThatWasNotCancelled() throws Exception {
        doGet("/api/owner/reports?" + WINDOW + "&restaurantId=" + first.getId(), owner)
            .andExpect(jsonPath("$.busiestHours", hasSize(3)))
            .andExpect(jsonPath("$.busiestHours[0].hour").value(12))
            .andExpect(jsonPath("$.busiestHours[0].orders").value(2))
            .andExpect(jsonPath("$.busiestHours[1].hour").value(19))      // ties on count are ordered by hour
            .andExpect(jsonPath("$.busiestHours[2].hour").value(23));
    }

    @Test
    void averageDeliveryTimeIsMeasuredFromPlacingAndFromPickUp() throws Exception {
        doGet("/api/owner/reports?" + WINDOW, owner)
            .andExpect(jsonPath("$.deliveryTime.deliveries").value(2))
            .andExpect(jsonPath("$.deliveryTime.avgMinutesPlacedToDelivered").value(30.0))     // (40 + 20) / 2
            .andExpect(jsonPath("$.deliveryTime.avgMinutesPickedUpToDelivered").value(17.5));   // (25 + 10) / 2
    }

    @Test
    void aPeriodWithoutDeliveriesHasNullAveragesAndZeroTotals() throws Exception {
        doGet("/api/owner/reports?from=2025-01-01&to=2025-01-02", owner)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalRevenue").value(0.0))
            .andExpect(jsonPath("$.revenuePerDay", hasSize(2)))
            .andExpect(jsonPath("$.topDishes", hasSize(0)))
            .andExpect(jsonPath("$.deliveryTime.deliveries").value(0))
            .andExpect(jsonPath("$.deliveryTime.avgMinutesPlacedToDelivered").doesNotExist());
    }

    @Test
    void ownerAskingAboutAnotherOwnersRestaurantGetsNotFound() throws Exception {
        doGet("/api/owner/reports?" + WINDOW + "&restaurantId=" + third.getId(), owner).andExpect(status().isNotFound());
    }

    @Test
    void invalidDateRangesAreRejected() throws Exception {
        doGet("/api/owner/reports?from=2026-03-12&to=2026-03-10", owner).andExpect(status().isBadRequest());
        doGet("/api/owner/reports?from=2024-01-01&to=2026-01-01", owner).andExpect(status().isBadRequest());
    }

    @Test
    void adminSeesAllRestaurantsAndCanFilter() throws Exception {
        doGet("/api/admin/reports?" + WINDOW, admin)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalRevenue").value(1260.0));         // 260 + the rival's 1000
        doGet("/api/admin/reports?" + WINDOW + "&restaurantId=" + third.getId(), admin)
            .andExpect(jsonPath("$.totalRevenue").value(1000.0));
        doGet("/api/admin/reports?" + WINDOW + "&restaurantId=999999", admin).andExpect(status().isNotFound());
    }

    @Test
    void reportsNeedTheRightRole() throws Exception {
        doGet("/api/owner/reports", null).andExpect(status().isUnauthorized());
        doGet("/api/admin/reports", null).andExpect(status().isUnauthorized());
        doGet("/api/owner/reports", customer).andExpect(status().isForbidden());
        doGet("/api/owner/reports", admin).andExpect(status().isForbidden());
        doGet("/api/admin/reports", owner).andExpect(status().isForbidden());
    }
}
