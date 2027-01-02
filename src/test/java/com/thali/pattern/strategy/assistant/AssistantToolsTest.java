package com.thali.pattern.strategy.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.thali.dto.CartOfferResponse;
import com.thali.dto.DishSearchCriteria;
import com.thali.dto.OrderSummaryResponse;
import com.thali.dto.PageResponse;
import com.thali.dto.RestaurantResponse;
import com.thali.dto.RestaurantSearchCriteria;
import com.thali.dto.RestaurantSort;
import com.thali.exception.BadRequestException;
import com.thali.model.ApprovalStatus;
import com.thali.model.OrderStatus;
import com.thali.service.MenuService;
import com.thali.service.OfferService;
import com.thali.service.OrderService;
import com.thali.service.RestaurantService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AssistantToolsTest {

    private static final String EMAIL = "asha@example.com";
    private static final ToolArguments NONE = new ToolArguments(Map.of());
    private static final ObjectMapper JSON = JsonMapper.builder().findAndAddModules().build();

    @Mock MenuService menuService;
    @Mock RestaurantService restaurantService;
    @Mock OfferService offerService;
    @Mock OrderService orderService;

    // ---- tools ----

    @Test
    void findDishesPassesTheFiltersOn() {
        new FindDishesTool(menuService).run(EMAIL, new ToolArguments(Map.of("text", " spicy ", "vegetarian_only", true, "max_price", 250)));

        verify(menuService).searchDishes(new DishSearchCriteria("spicy", null, null, true, new BigDecimal("250")), FindDishesTool.MAX_RESULTS);
    }

    @Test
    void findRestaurantsLeavesOutAddressPhoneAndPosition() throws Exception {
        RestaurantResponse restaurant = new RestaurantResponse(1L, "Spice Hub", "Curries", "Indian", "12 MG Road", "Pune", "9876543210",
            new BigDecimal("18.52"), new BigDecimal("73.85"), BigDecimal.TEN, BigDecimal.ONE, true, true, ApprovalStatus.APPROVED, null, null, 0);
        when(restaurantService.search(new RestaurantSearchCriteria(null, null, "Pune", false, null, null, null, null),
            RestaurantSort.RATING, true, 0, FindRestaurantsTool.MAX_RESULTS)).thenReturn(new PageResponse<>(List.of(restaurant), 0, 10, 1, 1));

        String json = JSON.writeValueAsString(new FindRestaurantsTool(restaurantService).run(EMAIL, new ToolArguments(Map.of("city", "Pune"))));

        assertThat(json).contains("Spice Hub", "Pune").doesNotContain("MG Road", "9876543210", "18.52", "73.85");
    }

    @Test
    void getMenuNeedsAnId() {
        GetMenuTool tool = new GetMenuTool(menuService);

        tool.run(EMAIL, new ToolArguments(Map.of("restaurant_id", 3.0))); // models may send whole numbers like this
        verify(menuService).getPublicMenu(3L);
        assertThatThrownBy(() -> tool.run(EMAIL, NONE)).isInstanceOf(BadRequestException.class).hasMessage("restaurant_id is required");
    }

    @Test
    void offersAreCheckedAgainstTheCartIfThereIsOne() {
        ListOffersTool tool = new ListOffersTool(offerService);
        List<CartOfferResponse> forCart = List.of(new CartOfferResponse(null, true, BigDecimal.TEN, null));
        when(offerService.listForCart(EMAIL)).thenReturn(forCart).thenReturn(List.of());
        when(offerService.listCurrent()).thenReturn(List.of());

        assertThat(tool.run(EMAIL, NONE)).isEqualTo(Map.of("checkedAgainstCart", true, "offers", forCart));
        assertThat(tool.run(EMAIL, NONE)).isEqualTo(Map.of("checkedAgainstCart", false, "offers", List.of()));
    }

    @Test
    void recentOrdersAreTheCustomersOwnWithoutTheirName() throws Exception {
        when(orderService.list(EMAIL, 0, RecentOrdersTool.MAX_RESULTS)).thenReturn(new PageResponse<>(List.of(new OrderSummaryResponse(
            9L, OrderStatus.PREPARING, "Spice Hub", "Asha Rao", BigDecimal.TEN, LocalDateTime.of(2026, 11, 10, 12, 0), null)), 0, 5, 1, 1));

        String json = JSON.writeValueAsString(new RecentOrdersTool(orderService).run(EMAIL, NONE));

        assertThat(json).contains("PREPARING", "Spice Hub").doesNotContain("Asha");
    }

    // ---- arguments ----

    @Test
    void argumentsOfTheWrongKindAreRefused() {
        ToolArguments arguments = new ToolArguments(Map.of("word", "abc", "negative", -1, "fraction", 1.5, "blank", " ", "long", "x".repeat(101)));

        assertThat(arguments.text("blank")).isNull();
        assertThat(arguments.number("missing")).isNull();
        assertThat(arguments.flag("missing")).isFalse();
        assertThatThrownBy(() -> arguments.number("word")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> arguments.number("negative")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> arguments.requiredId("fraction")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> arguments.text("long")).isInstanceOf(BadRequestException.class);
    }

    // ---- factory ----

    @Test
    void theFactoryFindsToolsByNameAndRefusesDuplicates() {
        GetMenuTool tool = new GetMenuTool(menuService);
        AssistantToolFactory factory = new AssistantToolFactory(List.of(tool, new ListOffersTool(offerService)));

        assertThat(factory.find("get_menu")).containsSame(tool);
        assertThat(factory.find("delete_everything")).isEmpty();
        assertThat(factory.all()).hasSize(2);
        assertThatThrownBy(() -> new AssistantToolFactory(List.of(tool, tool))).isInstanceOf(IllegalStateException.class);
    }
}
