package com.thali.controller;

import com.thali.dto.RestaurantResponse;
import com.thali.model.ApprovalStatus;
import com.thali.service.RestaurantService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Admins review new restaurants. SecurityConfig restricts /api/admin/** to ADMIN. */
@RestController
@RequestMapping("/api/admin/restaurants")
public class AdminRestaurantController {

    private final RestaurantService restaurantService;

    public AdminRestaurantController(RestaurantService restaurantService) {
        this.restaurantService = restaurantService;
    }

    @GetMapping
    public List<RestaurantResponse> list(@RequestParam(defaultValue = "PENDING") ApprovalStatus status) {
        return restaurantService.listByApprovalStatus(status);
    }

    @PostMapping("/{restaurantId}/approve")
    public RestaurantResponse approve(@PathVariable Long restaurantId) {
        return restaurantService.approve(restaurantId);
    }

    @PostMapping("/{restaurantId}/reject")
    public RestaurantResponse reject(@PathVariable Long restaurantId) {
        return restaurantService.reject(restaurantId);
    }
}
