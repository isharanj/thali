package com.thali.mapper;

import com.thali.dto.MenuCategoryResponse;
import com.thali.dto.MenuItemResponse;
import com.thali.model.MenuCategory;
import com.thali.model.MenuItem;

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
}
