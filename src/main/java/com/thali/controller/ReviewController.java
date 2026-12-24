package com.thali.controller;

import com.thali.dto.PageResponse;
import com.thali.dto.ReviewRequest;
import com.thali.dto.ReviewResponse;
import com.thali.service.ReviewService;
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

/** Writing a review belongs to the customer's order (CUSTOMER only, see SecurityConfig); reading a restaurant's reviews is public. */
@RestController
@RequestMapping("/api")
public class ReviewController {

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    /** Rate a delivered order. 409 if it is not delivered yet or already has a review. */
    @PostMapping("/orders/{orderId}/review")
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewResponse create(Authentication auth, @PathVariable Long orderId, @Valid @RequestBody ReviewRequest request) {
        return reviewService.create(auth.getName(), orderId, request);
    }

    @GetMapping("/restaurants/{restaurantId}/reviews")
    public PageResponse<ReviewResponse> list(@PathVariable Long restaurantId,
                                             @RequestParam(defaultValue = "0") @Min(0) int page,
                                             @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size) {
        return reviewService.listForRestaurant(restaurantId, page, size);
    }
}
