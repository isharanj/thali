package com.thali.repository;

import com.thali.model.Order;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Report queries, written as plain SQL because they are aggregations (GROUP BY, SUM, AVG) that do not map to entities.
 * Every query takes the restaurants in scope and a half-open time window [from, until), so it can use the
 * {@code idx_orders_restaurant_status_created} index. The service decides which restaurants the caller may see.
 */
public interface ReportRepository extends Repository<Order, Long> {

    interface DailyRevenueRow {
        String getDay();            // "2026-11-05": formatted in SQL so no date-type conversion is needed

        BigDecimal getRevenue();

        Number getOrderCount();
    }

    interface TopDishRow {
        String getName();

        Number getTotalQuantity();

        BigDecimal getRevenue();
    }

    interface HourRow {
        Number getHourOfDay();

        Number getOrderCount();
    }

    interface DeliveryTimeRow {
        Number getDeliveries();

        Number getAvgPlacedToDelivered();

        Number getAvgPickedUpToDelivered();
    }

    @Query(value = """
        SELECT DATE_FORMAT(o.created_at, '%Y-%m-%d') AS day,
               COALESCE(SUM(o.total_amount), 0)      AS revenue,
               COUNT(*)                              AS orderCount
        FROM orders o
        WHERE o.restaurant_id IN (:restaurantIds)
          AND o.status = 'DELIVERED'
          AND o.created_at >= :from AND o.created_at < :until
        GROUP BY DATE_FORMAT(o.created_at, '%Y-%m-%d')
        ORDER BY day
        """, nativeQuery = true)
    List<DailyRevenueRow> revenuePerDay(@Param("restaurantIds") Collection<Long> restaurantIds,
                                        @Param("from") LocalDateTime from, @Param("until") LocalDateTime until);

    @Query(value = """
        SELECT oi.item_name AS name, SUM(oi.quantity) AS totalQuantity, SUM(oi.line_total) AS revenue
        FROM order_items oi
        JOIN orders o ON o.id = oi.order_id
        WHERE o.restaurant_id IN (:restaurantIds)
          AND o.status = 'DELIVERED'
          AND o.created_at >= :from AND o.created_at < :until
        GROUP BY oi.item_name
        ORDER BY totalQuantity DESC, revenue DESC, name
        LIMIT 10
        """, nativeQuery = true)
    List<TopDishRow> topDishes(@Param("restaurantIds") Collection<Long> restaurantIds,
                               @Param("from") LocalDateTime from, @Param("until") LocalDateTime until);

    /** Cancelled orders are left out: they were never cooked, so they say nothing about how busy the kitchen is. */
    @Query(value = """
        SELECT HOUR(o.created_at) AS hourOfDay, COUNT(*) AS orderCount
        FROM orders o
        WHERE o.restaurant_id IN (:restaurantIds)
          AND o.status <> 'CANCELLED'
          AND o.created_at >= :from AND o.created_at < :until
        GROUP BY HOUR(o.created_at)
        ORDER BY orderCount DESC, hourOfDay
        """, nativeQuery = true)
    List<HourRow> busiestHours(@Param("restaurantIds") Collection<Long> restaurantIds,
                               @Param("from") LocalDateTime from, @Param("until") LocalDateTime until);

    /** One row, even with no deliveries (count 0, averages NULL). AVG ignores a NULL pick-up time. */
    @Query(value = """
        SELECT COUNT(*) AS deliveries,
               AVG(TIMESTAMPDIFF(SECOND, o.created_at, da.delivered_at)) / 60    AS avgPlacedToDelivered,
               AVG(TIMESTAMPDIFF(SECOND, da.picked_up_at, da.delivered_at)) / 60 AS avgPickedUpToDelivered
        FROM delivery_assignments da
        JOIN orders o ON o.id = da.order_id
        WHERE o.restaurant_id IN (:restaurantIds)
          AND o.status = 'DELIVERED'
          AND da.delivered_at IS NOT NULL
          AND o.created_at >= :from AND o.created_at < :until
        """, nativeQuery = true)
    DeliveryTimeRow deliveryTimes(@Param("restaurantIds") Collection<Long> restaurantIds,
                                  @Param("from") LocalDateTime from, @Param("until") LocalDateTime until);
}
