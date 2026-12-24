package com.thali.dto;

import java.util.List;

/** One category with its items, as shown on a restaurant's menu page. */
public record MenuSectionResponse(Long id, String name, int sortOrder, List<MenuItemResponse> items) {
}
