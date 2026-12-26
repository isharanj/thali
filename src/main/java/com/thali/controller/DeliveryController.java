package com.thali.controller;

import com.thali.dto.DeliveryAssignmentResponse;
import com.thali.dto.DeliveryProfileRequest;
import com.thali.dto.DeliveryProfileResponse;
import com.thali.dto.OrderResponse;
import com.thali.dto.RiderPositionRequest;
import com.thali.service.DeliveryService;
import com.thali.service.RiderTrackingService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Delivery partners see their own deliveries. SecurityConfig restricts /api/delivery/** to DELIVERY_PARTNER. */
@RestController
@RequestMapping("/api/delivery")
public class DeliveryController {

    private final DeliveryService deliveryService;
    private final RiderTrackingService trackingService;

    public DeliveryController(DeliveryService deliveryService, RiderTrackingService trackingService) {
        this.deliveryService = deliveryService;
        this.trackingService = trackingService;
    }

    @GetMapping("/assignments")
    public List<DeliveryAssignmentResponse> myAssignments(Authentication auth) {
        return deliveryService.listOwnAssignments(auth.getName());
    }

    /** Step 1: the partner agrees to take the delivery. */
    @PostMapping("/orders/{orderId}/accept")
    public OrderResponse accept(Authentication auth, @PathVariable Long orderId) {
        return deliveryService.accept(auth.getName(), orderId);
    }

    /** Step 2: the partner collects the food from the restaurant. */
    @PostMapping("/orders/{orderId}/pick-up")
    public OrderResponse pickUp(Authentication auth, @PathVariable Long orderId) {
        return deliveryService.pickUp(auth.getName(), orderId);
    }

    /** Step 3: the partner confirms they handed the order to the customer. */
    @PostMapping("/orders/{orderId}/deliver")
    public OrderResponse deliver(Authentication auth, @PathVariable Long orderId) {
        return deliveryService.markDelivered(auth.getName(), orderId);
    }

    /** Between steps 2 and 3: where the partner is now, for the customer's live map. */
    @PutMapping("/orders/{orderId}/position")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reportPosition(Authentication auth, @PathVariable Long orderId, @Valid @RequestBody RiderPositionRequest request) {
        trackingService.reportPosition(auth.getName(), orderId, request);
    }

    @GetMapping("/profile")
    public DeliveryProfileResponse profile(Authentication auth) {
        return deliveryService.getProfile(auth.getName());
    }

    /** Position and on-duty switch. Only on-duty partners are offered deliveries. */
    @PutMapping("/profile")
    public DeliveryProfileResponse updateProfile(Authentication auth, @Valid @RequestBody DeliveryProfileRequest request) {
        return deliveryService.updateProfile(auth.getName(), request);
    }
}
