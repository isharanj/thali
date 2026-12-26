package com.thali.controller;

import com.thali.dto.CheckoutRequest;
import com.thali.dto.OrderResponse;
import com.thali.dto.OrderSummaryResponse;
import com.thali.dto.PageResponse;
import com.thali.dto.ReasonRequest;
import com.thali.dto.TrackingResponse;
import com.thali.service.CheckoutService;
import com.thali.service.OrderService;
import com.thali.service.RiderTrackingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A customer places and follows their own orders. SecurityConfig restricts /api/orders/** to CUSTOMER. */
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final CheckoutService checkoutService;
    private final OrderService orderService;
    private final RiderTrackingService trackingService;

    public OrderController(CheckoutService checkoutService, OrderService orderService, RiderTrackingService trackingService) {
        this.checkoutService = checkoutService;
        this.orderService = orderService;
        this.trackingService = trackingService;
    }

    /** Checkout: turns the caller's cart into an order. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse checkout(Authentication auth, @Valid @RequestBody CheckoutRequest request) {
        return checkoutService.checkout(auth.getName(), request);
    }

    @GetMapping
    public PageResponse<OrderSummaryResponse> list(Authentication auth,
                                                   @RequestParam(defaultValue = "0") @Min(0) int page,
                                                   @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size) {
        return orderService.list(auth.getName(), page, size);
    }

    @GetMapping("/{orderId}")
    public OrderResponse get(Authentication auth, @PathVariable Long orderId) {
        return orderService.get(auth.getName(), orderId);
    }

    /** The points on the live map: restaurant, address and (while the order is on its way) the rider. */
    @GetMapping("/{orderId}/tracking")
    public TrackingResponse track(Authentication auth, @PathVariable Long orderId) {
        return trackingService.track(auth.getName(), orderId);
    }

    @PostMapping("/{orderId}/cancel")
    public OrderResponse cancel(Authentication auth, @PathVariable Long orderId,
                                @Valid @RequestBody(required = false) ReasonRequest request) {
        return orderService.cancel(auth.getName(), orderId, request == null ? null : request.reason());
    }
}
