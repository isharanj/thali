package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.dto.DishSearchCriteria;
import com.thali.dto.MenuCategoryRequest;
import com.thali.dto.MenuCategoryResponse;
import com.thali.dto.MenuItemRequest;
import com.thali.dto.MenuItemResponse;
import com.thali.dto.MenuResponse;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.MenuCategory;
import com.thali.model.MenuItem;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.MenuCategoryRepository;
import com.thali.repository.MenuItemRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;

@ExtendWith(MockitoExtension.class)
class MenuServiceTest {

    private static final String OWNER = "owner@example.com";

    @Mock RestaurantService restaurantService;
    @Mock MenuCategoryRepository menuCategoryRepository;
    @Mock MenuItemRepository menuItemRepository;
    @InjectMocks MenuService menuService;

    private final User owner = withId(new User(OWNER, "h", "Ravi", Role.RESTAURANT_OWNER), 7L);
    private final Restaurant restaurant = withId(new Restaurant(owner, "Spice Hub", "12 MG Road", "Pune"), 1L);
    private final MenuCategory mains = withId(new MenuCategory(restaurant, "Mains", 1), 10L);

    private static MenuItemRequest itemRequest(Long categoryId, Boolean available) {
        return new MenuItemRequest(categoryId, " Paneer Tikka ", "Grilled", new BigDecimal("180.00"), true, available, null);
    }

    // ---- categories ----

    @Test
    void createCategorySavesTrimmedNameWithDefaultSortOrder() {
        when(restaurantService.findOwnedRestaurant(OWNER, 1L)).thenReturn(restaurant);
        when(menuCategoryRepository.existsByRestaurantIdAndNameIgnoreCase(1L, "Starters")).thenReturn(false);
        when(menuCategoryRepository.save(any(MenuCategory.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MenuCategoryResponse response = menuService.createCategory(OWNER, 1L, new MenuCategoryRequest(" Starters ", null));

        assertThat(response.name()).isEqualTo("Starters");
        assertThat(response.sortOrder()).isZero();
        assertThat(response.restaurantId()).isEqualTo(1L);
    }

    @Test
    void createCategoryRejectsDuplicateNameInSameRestaurant() {
        when(restaurantService.findOwnedRestaurant(OWNER, 1L)).thenReturn(restaurant);
        when(menuCategoryRepository.existsByRestaurantIdAndNameIgnoreCase(1L, "Mains")).thenReturn(true);

        assertThatThrownBy(() -> menuService.createCategory(OWNER, 1L, new MenuCategoryRequest("Mains", 1)))
            .isInstanceOf(BusinessRuleException.class);
        verify(menuCategoryRepository, never()).save(any());
    }

    @Test
    void createCategoryInSomeoneElsesRestaurantFailsBeforeAnythingIsSaved() {
        when(restaurantService.findOwnedRestaurant(OWNER, 2L)).thenThrow(new ResourceNotFoundException("Restaurant not found"));

        assertThatThrownBy(() -> menuService.createCategory(OWNER, 2L, new MenuCategoryRequest("Mains", 1)))
            .isInstanceOf(ResourceNotFoundException.class);
        verify(menuCategoryRepository, never()).save(any());
    }

    // ---- items ----

    @Test
    void createItemDefaultsToAvailable() {
        when(restaurantService.findOwnedRestaurant(OWNER, 1L)).thenReturn(restaurant);
        when(menuCategoryRepository.findByIdAndRestaurantId(10L, 1L)).thenReturn(Optional.of(mains));
        when(menuItemRepository.save(any(MenuItem.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MenuItemResponse response = menuService.createItem(OWNER, 1L, itemRequest(10L, null));

        assertThat(response.name()).isEqualTo("Paneer Tikka");
        assertThat(response.price()).isEqualByComparingTo("180.00");
        assertThat(response.available()).isTrue();
        assertThat(response.vegetarian()).isTrue();
        assertThat(response.categoryId()).isEqualTo(10L);
    }

    @Test
    void createItemRejectsCategoryOfAnotherRestaurant() {
        when(restaurantService.findOwnedRestaurant(OWNER, 1L)).thenReturn(restaurant);
        when(menuCategoryRepository.findByIdAndRestaurantId(99L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> menuService.createItem(OWNER, 1L, itemRequest(99L, true)))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasMessageContaining("category");
        verify(menuItemRepository, never()).save(any());
    }

    @Test
    void updateItemChangesPriceAndAvailability() {
        MenuItem existing = withId(new MenuItem(mains, "Paneer Tikka", new BigDecimal("150.00")), 100L);
        when(restaurantService.findOwnedRestaurant(OWNER, 1L)).thenReturn(restaurant);
        when(menuItemRepository.findByIdAndCategoryRestaurantId(100L, 1L)).thenReturn(Optional.of(existing));
        when(menuCategoryRepository.findByIdAndRestaurantId(10L, 1L)).thenReturn(Optional.of(mains));

        MenuItemResponse response = menuService.updateItem(OWNER, 1L, 100L, itemRequest(10L, false));

        assertThat(response.price()).isEqualByComparingTo("180.00");
        assertThat(response.available()).isFalse();
        assertThat(existing.getPrice()).isEqualByComparingTo("180.00");
    }

    // ---- availability ----

    @Test
    void setItemAvailabilitySwitchesOnlyThatFlag() {
        MenuItem existing = withId(new MenuItem(mains, "Paneer Tikka", new BigDecimal("150.00")), 100L);
        when(restaurantService.findOwnedRestaurant(OWNER, 1L)).thenReturn(restaurant);
        when(menuItemRepository.findByIdAndCategoryRestaurantId(100L, 1L)).thenReturn(Optional.of(existing));

        MenuItemResponse off = menuService.setItemAvailability(OWNER, 1L, 100L, false);

        assertThat(off.available()).isFalse();
        assertThat(off.price()).isEqualByComparingTo("150.00");
        assertThat(existing.isAvailable()).isFalse();
        assertThat(menuService.setItemAvailability(OWNER, 1L, 100L, true).available()).isTrue();
    }

    @Test
    void setItemAvailabilityOfAnotherRestaurantsItemIsNotFound() {
        when(restaurantService.findOwnedRestaurant(OWNER, 1L)).thenReturn(restaurant);
        when(menuItemRepository.findByIdAndCategoryRestaurantId(555L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> menuService.setItemAvailability(OWNER, 1L, 555L, false))
            .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---- reading the menu ----

    @Test
    void publicMenuGroupsAvailableItemsUnderTheirCategoryAndKeepsEmptyCategories() {
        MenuCategory desserts = withId(new MenuCategory(restaurant, "Desserts", 2), 11L);
        MenuItem paneer = withId(new MenuItem(mains, "Paneer Tikka", new BigDecimal("180.00")), 100L);
        MenuItem naan = withId(new MenuItem(mains, "Naan", new BigDecimal("40.00")), 101L);
        when(restaurantService.findPublicRestaurant(1L)).thenReturn(restaurant);
        when(menuItemRepository.findMenuItems(1L, true)).thenReturn(List.of(naan, paneer));
        when(menuCategoryRepository.findByRestaurantIdOrderBySortOrder(1L)).thenReturn(List.of(mains, desserts));

        MenuResponse menu = menuService.getPublicMenu(1L);

        assertThat(menu.restaurantName()).isEqualTo("Spice Hub");
        assertThat(menu.categories()).extracting("name").containsExactly("Mains", "Desserts");
        assertThat(menu.categories().get(0).items()).extracting("name").containsExactly("Naan", "Paneer Tikka");
        assertThat(menu.categories().get(1).items()).isEmpty();
    }

    @Test
    void publicMenuOfAHiddenRestaurantIsNotFoundAndLoadsNothing() {
        when(restaurantService.findPublicRestaurant(9L)).thenThrow(new ResourceNotFoundException("Restaurant not found"));

        assertThatThrownBy(() -> menuService.getPublicMenu(9L)).isInstanceOf(ResourceNotFoundException.class);
        verify(menuItemRepository, never()).findMenuItems(any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void ownerMenuIncludesItemsThatAreSwitchedOff() {
        MenuItem soldOut = withId(new MenuItem(mains, "Sold Out", new BigDecimal("99.00")), 102L);
        soldOut.setAvailable(false);
        when(restaurantService.findOwnedRestaurant(OWNER, 1L)).thenReturn(restaurant);
        when(menuItemRepository.findMenuItems(1L, false)).thenReturn(List.of(soldOut));
        when(menuCategoryRepository.findByRestaurantIdOrderBySortOrder(1L)).thenReturn(List.of(mains));

        MenuResponse menu = menuService.getOwnerMenu(OWNER, 1L);

        assertThat(menu.categories().get(0).items()).singleElement().satisfies(item -> assertThat(item.available()).isFalse());
    }

    @Test
    void updateItemOfAnotherRestaurantIsNotFound() {
        when(restaurantService.findOwnedRestaurant(OWNER, 1L)).thenReturn(restaurant);
        when(menuItemRepository.findByIdAndCategoryRestaurantId(555L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> menuService.updateItem(OWNER, 1L, 555L, itemRequest(10L, true)))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasMessageContaining("item");
    }

    @Test
    void searchDishesSaysWhereEachDishIsSold() {
        restaurant.setCuisine("Indian");
        MenuItem paneer = withId(new MenuItem(mains, "Paneer Tikka", new BigDecimal("180.00")), 100L);
        when(menuItemRepository.searchDishes("paneer", "Indian", "Pune", true, BigDecimal.TEN, Limit.of(15))).thenReturn(List.of(paneer));

        assertThat(menuService.searchDishes(new DishSearchCriteria("paneer", "Indian", "Pune", true, BigDecimal.TEN), 15)).singleElement()
            .satisfies(dish -> {
                assertThat(dish.name()).isEqualTo("Paneer Tikka");
                assertThat(dish.restaurantId()).isEqualTo(1L);
                assertThat(dish.restaurantName()).isEqualTo("Spice Hub");
                assertThat(dish.city()).isEqualTo("Pune");
            });
    }
}
