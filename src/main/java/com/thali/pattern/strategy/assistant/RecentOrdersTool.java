package com.thali.pattern.strategy.assistant;

import com.thali.dto.OrderSummaryResponse;
import com.thali.model.OrderStatus;
import com.thali.service.OrderService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.springframework.stereotype.Component;

// Design pattern: Strategy - one interchangeable lookup of the assistant: the customer's own latest orders.
@Component
public class RecentOrdersTool implements AssistantTool {

    static final int MAX_RESULTS = 5;

    /** Leaves out the customer's name. */
    record RecentOrder(Long id, OrderStatus status, String restaurantName, BigDecimal totalAmount, LocalDateTime placedAt) {

        static RecentOrder from(OrderSummaryResponse order) {
            return new RecentOrder(order.id(), order.status(), order.restaurantName(), order.totalAmount(), order.placedAt());
        }
    }

    private final OrderService orderService;

    public RecentOrdersTool(OrderService orderService) {
        this.orderService = orderService;
    }

    @Override
    public String name() {
        return "list_my_orders";
    }

    @Override
    public String description() {
        return "Lists the customer's own " + MAX_RESULTS + " latest orders with their status, newest first. Use it for questions like "
            + "'where is my order'. It does not know an arrival time; the order's page shows a live map while it is on its way.";
    }

    @Override
    public Object run(String customerEmail, ToolArguments arguments) {
        return orderService.list(customerEmail, 0, MAX_RESULTS).content().stream().map(RecentOrder::from).toList();
    }
}
