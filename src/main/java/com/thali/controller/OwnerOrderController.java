package com.thali.controller;

import com.thali.dto.OrderResponse;
import com.thali.dto.OrderSummaryResponse;
import com.thali.dto.PageResponse;
import com.thali.dto.ReasonRequest;
import com.thali.model.OrderStatus;
import com.thali.service.RestaurantOrderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Restaurant owners work through the orders of their own restaurants. SecurityConfig restricts /api/owner/** to RESTAURANT_OWNER. */
@RestController
@RequestMapping("/api/owner/orders")
public class OwnerOrderController {

    private final RestaurantOrderService restaurantOrderService;

    public OwnerOrderController(RestaurantOrderService restaurantOrderService) {
        this.restaurantOrderService = restaurantOrderService;
    }

    @GetMapping
    public PageResponse<OrderSummaryResponse> list(Authentication auth,
                                                   @RequestParam(required = false) OrderStatus status,
                                                   @RequestParam(defaultValue = "0") @Min(0) int page,
                                                   @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size) {
        return restaurantOrderService.list(auth.getName(), status, page, size);
    }

    @GetMapping("/{orderId}")
    public OrderResponse get(Authentication auth, @PathVariable Long orderId) {
        return restaurantOrderService.get(auth.getName(), orderId);
    }

    @PostMapping("/{orderId}/accept")
    public OrderResponse accept(Authentication auth, @PathVariable Long orderId) {
        return restaurantOrderService.accept(auth.getName(), orderId);
    }

    @PostMapping("/{orderId}/reject")
    public OrderResponse reject(Authentication auth, @PathVariable Long orderId,
                                @Valid @RequestBody(required = false) ReasonRequest request) {
        return restaurantOrderService.reject(auth.getName(), orderId, request == null ? null : request.reason());
    }

    @PostMapping("/{orderId}/start-preparing")
    public OrderResponse startPreparing(Authentication auth, @PathVariable Long orderId) {
        return restaurantOrderService.startPreparing(auth.getName(), orderId);
    }

    /** Offers the order to a delivery partner again (or for the first time if nobody was available). */
    @PostMapping("/{orderId}/assign")
    public OrderResponse assign(Authentication auth, @PathVariable Long orderId) {
        return restaurantOrderService.assignPartner(auth.getName(), orderId);
    }
}
