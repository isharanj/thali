package com.thali.service;

import com.thali.dto.DishResponse;
import com.thali.dto.DishSearchCriteria;
import com.thali.dto.MenuCategoryRequest;
import com.thali.dto.MenuCategoryResponse;
import com.thali.dto.MenuItemRequest;
import com.thali.dto.MenuItemResponse;
import com.thali.dto.MenuResponse;
import com.thali.dto.MenuSectionResponse;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.mapper.MenuMapper;
import com.thali.model.MenuCategory;
import com.thali.model.MenuItem;
import com.thali.model.Restaurant;
import com.thali.repository.MenuCategoryRepository;
import com.thali.repository.MenuItemRepository;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Menu management for restaurant owners. Every method first proves the restaurant belongs to the caller. */
@Service
public class MenuService {

    private final RestaurantService restaurantService;
    private final MenuCategoryRepository menuCategoryRepository;
    private final MenuItemRepository menuItemRepository;

    public MenuService(RestaurantService restaurantService, MenuCategoryRepository menuCategoryRepository,
                       MenuItemRepository menuItemRepository) {
        this.restaurantService = restaurantService;
        this.menuCategoryRepository = menuCategoryRepository;
        this.menuItemRepository = menuItemRepository;
    }

    @Transactional
    public MenuCategoryResponse createCategory(String ownerEmail, Long restaurantId, MenuCategoryRequest request) {
        Restaurant restaurant = restaurantService.findOwnedRestaurant(ownerEmail, restaurantId);
        String name = request.name().trim();
        if (menuCategoryRepository.existsByRestaurantIdAndNameIgnoreCase(restaurant.getId(), name)) {
            throw new BusinessRuleException("This restaurant already has a category named '" + name + "'");
        }
        int sortOrder = request.sortOrder() == null ? 0 : request.sortOrder();
        return MenuMapper.toResponse(menuCategoryRepository.save(new MenuCategory(restaurant, name, sortOrder)));
    }

    @Transactional
    public MenuItemResponse createItem(String ownerEmail, Long restaurantId, MenuItemRequest request) {
        Restaurant restaurant = restaurantService.findOwnedRestaurant(ownerEmail, restaurantId);
        MenuCategory category = findCategory(restaurant, request.categoryId());
        MenuItem item = new MenuItem(category, request.name().trim(), request.price());
        applyDetails(item, request);
        return MenuMapper.toResponse(menuItemRepository.save(item));
    }

    @Transactional
    public MenuItemResponse updateItem(String ownerEmail, Long restaurantId, Long itemId, MenuItemRequest request) {
        Restaurant restaurant = restaurantService.findOwnedRestaurant(ownerEmail, restaurantId);
        MenuItem item = menuItemRepository.findByIdAndCategoryRestaurantId(itemId, restaurant.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Menu item not found"));
        item.setCategory(findCategory(restaurant, request.categoryId()));
        item.setName(request.name().trim());
        item.setPrice(request.price());
        applyDetails(item, request);
        return MenuMapper.toResponse(item);
    }

    /** Switches a dish on or off the menu without touching anything else (the "sold out" button). */
    @Transactional
    public MenuItemResponse setItemAvailability(String ownerEmail, Long restaurantId, Long itemId, boolean available) {
        Restaurant restaurant = restaurantService.findOwnedRestaurant(ownerEmail, restaurantId);
        MenuItem item = menuItemRepository.findByIdAndCategoryRestaurantId(itemId, restaurant.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Menu item not found"));
        item.setAvailable(available);
        return MenuMapper.toResponse(item);
    }

    /** What customers see: available items only. */
    @Transactional(readOnly = true)
    public MenuResponse getPublicMenu(Long restaurantId) {
        return buildMenu(restaurantService.findPublicRestaurant(restaurantId), true);
    }

    /** Dishes across all restaurants customers may see, open and best rated restaurants first, at most {@code maxResults}. */
    @Transactional(readOnly = true)
    public List<DishResponse> searchDishes(DishSearchCriteria criteria, int maxResults) {
        return menuItemRepository.searchDishes(criteria.text(), criteria.cuisine(), criteria.city(), criteria.vegetarianOnly(),
            criteria.maxPrice(), Limit.of(maxResults)).stream().map(MenuMapper::toDish).toList();
    }

    /** What the owner sees: everything, including items switched off. */
    @Transactional(readOnly = true)
    public MenuResponse getOwnerMenu(String ownerEmail, Long restaurantId) {
        return buildMenu(restaurantService.findOwnedRestaurant(ownerEmail, restaurantId), false);
    }

    /** Two queries in total (categories, then all items), grouped in memory: no query per category or per item. */
    private MenuResponse buildMenu(Restaurant restaurant, boolean onlyAvailable) {
        Map<Long, List<MenuItemResponse>> itemsByCategory = menuItemRepository.findMenuItems(restaurant.getId(), onlyAvailable).stream()
            .collect(Collectors.groupingBy(item -> item.getCategory().getId(), Collectors.mapping(item -> MenuMapper.toResponse(item), Collectors.toList())));
        List<MenuSectionResponse> sections = menuCategoryRepository.findByRestaurantIdOrderBySortOrder(restaurant.getId()).stream()
            .map(category -> new MenuSectionResponse(category.getId(), category.getName(), category.getSortOrder(),
                itemsByCategory.getOrDefault(category.getId(), List.of())))
            .toList();
        return new MenuResponse(restaurant.getId(), restaurant.getName(), sections);
    }

    /** The category must belong to the same restaurant, so an owner can't attach items to someone else's menu. */
    private MenuCategory findCategory(Restaurant restaurant, Long categoryId) {
        return menuCategoryRepository.findByIdAndRestaurantId(categoryId, restaurant.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Menu category not found"));
    }

    private void applyDetails(MenuItem item, MenuItemRequest request) {
        item.setDescription(request.description());
        item.setVegetarian(request.vegetarian());
        item.setAvailable(request.available() == null || request.available());
        item.setImageUrl(request.imageUrl());
    }
}
