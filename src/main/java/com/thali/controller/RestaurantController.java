package com.thali.controller;

import com.thali.dto.MenuResponse;
import com.thali.dto.NearestCityResponse;
import com.thali.dto.PageResponse;
import com.thali.dto.RestaurantResponse;
import com.thali.dto.RestaurantSearchCriteria;
import com.thali.dto.RestaurantSort;
import com.thali.service.MenuService;
import com.thali.service.RestaurantService;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public browsing: only approved, active restaurants. */
@RestController
@RequestMapping("/api/restaurants")
public class RestaurantController {

    private final RestaurantService restaurantService;
    private final MenuService menuService;

    public RestaurantController(RestaurantService restaurantService, MenuService menuService) {
        this.restaurantService = restaurantService;
        this.menuService = menuService;
    }

    /** Search and browse. Every parameter is optional; filters combine with AND. {@code q} searches names, cuisines and dishes at once. {@code page} starts at 0. */
    @GetMapping
    public PageResponse<RestaurantResponse> search(
            @RequestParam(name = "q", required = false) @Size(max = 100) String searchText,
            @RequestParam(required = false) @Size(max = 100) String name,
            @RequestParam(required = false) @Size(max = 60) String cuisine,
            @RequestParam(required = false) @Size(max = 80) String city,
            @RequestParam(required = false) Boolean vegOnly,
            @RequestParam(required = false) @PositiveOrZero BigDecimal minPrice,
            @RequestParam(required = false) @PositiveOrZero BigDecimal maxPrice,
            @RequestParam(required = false) @DecimalMin("1") @DecimalMax("5") BigDecimal minRating,
            @RequestParam(defaultValue = "NAME") RestaurantSort sortBy,
            @RequestParam(defaultValue = "false") boolean descending,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size) {
        RestaurantSearchCriteria criteria = new RestaurantSearchCriteria(name, cuisine, city, vegOnly, minPrice, maxPrice, searchText, minRating);
        return restaurantService.search(criteria, sortBy, descending, page, size);
    }

    /** The delivery city closest to a position, so the home page can fill in "Your city". The position is not stored. */
    @GetMapping("/nearest-city")
    public NearestCityResponse nearestCity(
            @RequestParam @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
            @RequestParam @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude) {
        return restaurantService.nearestCity(latitude, longitude);
    }

    @GetMapping("/{restaurantId}")
    public RestaurantResponse get(@PathVariable Long restaurantId) {
        return restaurantService.getPublic(restaurantId);
    }

    /** The menu of an approved restaurant: categories with their available items. */
    @GetMapping("/{restaurantId}/menu")
    public MenuResponse menu(@PathVariable Long restaurantId) {
        return menuService.getPublicMenu(restaurantId);
    }
}
