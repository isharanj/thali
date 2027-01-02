package com.thali.pattern.strategy.assistant;

import com.thali.dto.RestaurantResponse;
import com.thali.dto.RestaurantSearchCriteria;
import com.thali.dto.RestaurantSort;
import com.thali.service.RestaurantService;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.stereotype.Component;

// Design pattern: Strategy - one interchangeable lookup of the assistant: restaurants.
@Component
public class FindRestaurantsTool implements AssistantTool {

    static final int MAX_RESULTS = 10;

    /** Leaves out the restaurant's street address, phone number and position, which no answer needs. */
    record FoundRestaurant(Long id, String name, String description, String cuisine, String city, BigDecimal deliveryFee,
                           BigDecimal minOrderAmount, boolean open, BigDecimal rating, int ratingCount) {

        static FoundRestaurant from(RestaurantResponse restaurant) {
            return new FoundRestaurant(restaurant.id(), restaurant.name(), restaurant.description(), restaurant.cuisine(), restaurant.city(),
                restaurant.deliveryFee(), restaurant.minOrderAmount(), restaurant.open(), restaurant.rating(), restaurant.ratingCount());
        }
    }

    private final RestaurantService restaurantService;

    public FindRestaurantsTool(RestaurantService restaurantService) {
        this.restaurantService = restaurantService;
    }

    @Override
    public String name() {
        return "find_restaurants";
    }

    @Override
    public String description() {
        return "Searches restaurants, best rated first, at most " + MAX_RESULTS
            + ". Use it for questions about restaurants, ratings, delivery fees or minimum orders, and to find a restaurant's id.";
    }

    @Override
    public Map<String, Object> parameters() {
        return Map.of(
            "text", AssistantTool.parameter("string", "Part of a restaurant's name, its cuisine or a dish it sells"),
            "cuisine", AssistantTool.parameter("string", "Exact cuisine, such as North Indian"),
            "city", AssistantTool.parameter("string", "The customer's city, if they said it"),
            "pure_vegetarian", AssistantTool.parameter("boolean", "True for restaurants that sell only vegetarian food"),
            "min_rating", AssistantTool.parameter("number", "Lowest average rating, 1 to 5"));
    }

    @Override
    public Object run(String customerEmail, ToolArguments arguments) {
        RestaurantSearchCriteria criteria = new RestaurantSearchCriteria(null, arguments.text("cuisine"), arguments.text("city"),
            arguments.flag("pure_vegetarian"), null, null, arguments.text("text"), arguments.number("min_rating"));
        return restaurantService.search(criteria, RestaurantSort.RATING, true, 0, MAX_RESULTS).content().stream()
            .map(FoundRestaurant::from).toList();
    }
}
