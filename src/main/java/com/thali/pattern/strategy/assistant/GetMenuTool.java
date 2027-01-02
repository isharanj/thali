package com.thali.pattern.strategy.assistant;

import com.thali.service.MenuService;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

// Design pattern: Strategy - one interchangeable lookup of the assistant: the menu of one restaurant.
@Component
public class GetMenuTool implements AssistantTool {

    private final MenuService menuService;

    public GetMenuTool(MenuService menuService) {
        this.menuService = menuService;
    }

    @Override
    public String name() {
        return "get_menu";
    }

    @Override
    public String description() {
        return "Returns the whole menu of one restaurant with prices in Indian rupees. Get the id from find_restaurants or find_dishes first.";
    }

    @Override
    public Map<String, Object> parameters() {
        return Map.of("restaurant_id", AssistantTool.parameter("integer", "The restaurant's id"));
    }

    @Override
    public List<String> requiredParameters() {
        return List.of("restaurant_id");
    }

    @Override
    public Object run(String customerEmail, ToolArguments arguments) {
        return menuService.getPublicMenu(arguments.requiredId("restaurant_id"));
    }
}
