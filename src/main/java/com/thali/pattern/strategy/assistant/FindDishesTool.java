package com.thali.pattern.strategy.assistant;

import com.thali.dto.DishSearchCriteria;
import com.thali.service.MenuService;
import java.util.Map;
import org.springframework.stereotype.Component;

// Design pattern: Strategy - one interchangeable lookup of the assistant: dishes across all restaurants.
@Component
public class FindDishesTool implements AssistantTool {

    static final int MAX_RESULTS = 15;

    private final MenuService menuService;

    public FindDishesTool(MenuService menuService) {
        this.menuService = menuService;
    }

    @Override
    public String name() {
        return "find_dishes";
    }

    @Override
    public String description() {
        return "Searches available dishes across all restaurants, best rated restaurants first, at most " + MAX_RESULTS
            + ". Use it when the customer describes food, a diet or a budget per dish. Prices are in Indian rupees.";
    }

    @Override
    public Map<String, Object> parameters() {
        return Map.of(
            "text", AssistantTool.parameter("string", "One word to look for in the dish's name or description, such as biryani. "
                + "Only this exact text is found, so search again with related words"),
            "cuisine", AssistantTool.parameter("string", "Exact cuisine, such as North Indian"),
            "city", AssistantTool.parameter("string", "The customer's city, if they said it"),
            "vegetarian_only", AssistantTool.parameter("boolean", "True to leave out non-vegetarian dishes"),
            "max_price", AssistantTool.parameter("number", "Highest price of one dish in rupees"));
    }

    @Override
    public Object run(String customerEmail, ToolArguments arguments) {
        return menuService.searchDishes(new DishSearchCriteria(arguments.text("text"), arguments.text("cuisine"), arguments.text("city"),
            arguments.flag("vegetarian_only"), arguments.number("max_price")), MAX_RESULTS);
    }
}
