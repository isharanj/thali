package com.thali.dto;

import java.util.List;

public record MenuResponse(Long restaurantId, String restaurantName, List<MenuSectionResponse> categories) {
}
