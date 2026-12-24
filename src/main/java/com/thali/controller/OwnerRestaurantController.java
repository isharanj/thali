package com.thali.controller;

import com.thali.dto.AvailabilityRequest;
import com.thali.dto.MenuCategoryRequest;
import com.thali.dto.MenuCategoryResponse;
import com.thali.dto.MenuItemRequest;
import com.thali.dto.MenuItemResponse;
import com.thali.dto.MenuResponse;
import com.thali.dto.RestaurantRequest;
import com.thali.dto.RestaurantResponse;
import com.thali.service.MenuService;
import com.thali.service.RestaurantService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Restaurant owners manage their own restaurants and menus. SecurityConfig restricts /api/owner/** to RESTAURANT_OWNER. */
@RestController
@RequestMapping("/api/owner/restaurants")
public class OwnerRestaurantController {

    private final RestaurantService restaurantService;
    private final MenuService menuService;

    public OwnerRestaurantController(RestaurantService restaurantService, MenuService menuService) {
        this.restaurantService = restaurantService;
        this.menuService = menuService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RestaurantResponse create(Authentication auth, @Valid @RequestBody RestaurantRequest request) {
        return restaurantService.create(auth.getName(), request);
    }

    @GetMapping
    public List<RestaurantResponse> listMine(Authentication auth) {
        return restaurantService.listOwn(auth.getName());
    }

    @PutMapping("/{restaurantId}")
    public RestaurantResponse update(Authentication auth, @PathVariable Long restaurantId,
                                     @Valid @RequestBody RestaurantRequest request) {
        return restaurantService.update(auth.getName(), restaurantId, request);
    }

    @PostMapping("/{restaurantId}/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public MenuCategoryResponse createCategory(Authentication auth, @PathVariable Long restaurantId,
                                               @Valid @RequestBody MenuCategoryRequest request) {
        return menuService.createCategory(auth.getName(), restaurantId, request);
    }

    @PostMapping("/{restaurantId}/menu-items")
    @ResponseStatus(HttpStatus.CREATED)
    public MenuItemResponse createItem(Authentication auth, @PathVariable Long restaurantId,
                                       @Valid @RequestBody MenuItemRequest request) {
        return menuService.createItem(auth.getName(), restaurantId, request);
    }

    /** The full menu, including items switched off. */
    @GetMapping("/{restaurantId}/menu")
    public MenuResponse menu(Authentication auth, @PathVariable Long restaurantId) {
        return menuService.getOwnerMenu(auth.getName(), restaurantId);
    }

    @PatchMapping("/{restaurantId}/menu-items/{itemId}/availability")
    public MenuItemResponse setAvailability(Authentication auth, @PathVariable Long restaurantId, @PathVariable Long itemId,
                                            @Valid @RequestBody AvailabilityRequest request) {
        return menuService.setItemAvailability(auth.getName(), restaurantId, itemId, request.available());
    }

    @PutMapping("/{restaurantId}/menu-items/{itemId}")
    public MenuItemResponse updateItem(Authentication auth, @PathVariable Long restaurantId, @PathVariable Long itemId,
                                       @Valid @RequestBody MenuItemRequest request) {
        return menuService.updateItem(auth.getName(), restaurantId, itemId, request);
    }
}
