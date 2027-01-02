package com.thali.mapper;

import com.thali.dto.DishResponse;
import com.thali.dto.MenuCategoryResponse;
import com.thali.dto.MenuItemResponse;
import com.thali.model.MenuCategory;
import com.thali.model.MenuItem;
import com.thali.model.Restaurant;

public final class MenuMapper {

    private MenuMapper() {
    }

    public static MenuCategoryResponse toResponse(MenuCategory category) {
        return new MenuCategoryResponse(category.getId(), category.getRestaurant().getId(), category.getName(), category.getSortOrder());
    }

    public static MenuItemResponse toResponse(MenuItem item) {
        return new MenuItemResponse(
            item.getId(),
            item.getCategory().getId(),
            item.getName(),
            item.getDescription(),
            item.getPrice(),
            item.isVegetarian(),
            item.isAvailable(),
            item.getImageUrl());
    }

    /** Reads the item's restaurant too, so load it together with the item (see MenuItemRepository.searchDishes). */
    public static DishResponse toDish(MenuItem item) {
        Restaurant restaurant = item.getCategory().getRestaurant();
        return new DishResponse(item.getId(), item.getName(), item.getDescription(), item.getPrice(), item.isVegetarian(),
            restaurant.getId(), restaurant.getName(), restaurant.getCuisine(), restaurant.getCity(), restaurant.isOpen(), restaurant.getRatingAverage());
    }
}
