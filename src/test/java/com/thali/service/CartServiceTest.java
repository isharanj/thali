package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.dto.AddCartItemRequest;
import com.thali.dto.CartResponse;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.CartRestaurantConflictException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.ApprovalStatus;
import com.thali.model.Cart;
import com.thali.model.CartItem;
import com.thali.model.MenuCategory;
import com.thali.model.MenuItem;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.CartRepository;
import com.thali.repository.MenuItemRepository;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    private static final String EMAIL = "asha@example.com";

    @Mock CartRepository cartRepository;
    @Mock MenuItemRepository menuItemRepository;
    @Mock UserService userService;
    @InjectMocks CartService cartService;

    private final User customer = withId(new User(EMAIL, "h", "Asha", Role.CUSTOMER), 5L);
    private final User owner = withId(new User("owner@example.com", "h", "Ravi", Role.RESTAURANT_OWNER), 7L);

    private Restaurant spiceHub;
    private Restaurant dosaCorner;
    private MenuItem paneer;   // Spice Hub, 180.00
    private MenuItem naan;     // Spice Hub, 40.00
    private MenuItem dosa;     // Dosa Corner, 80.00

    @BeforeEach
    void setUp() {
        spiceHub = approvedRestaurant(1L, "Spice Hub");
        dosaCorner = approvedRestaurant(2L, "Dosa Corner");
        paneer = menuItem(100L, spiceHub, "Paneer Tikka", "180.00");
        naan = menuItem(101L, spiceHub, "Naan", "40.00");
        dosa = menuItem(200L, dosaCorner, "Masala Dosa", "80.00");
    }

    private Restaurant approvedRestaurant(long id, String name) {
        Restaurant restaurant = withId(new Restaurant(owner, name, "1 Main St", "Pune"), id);
        restaurant.setApprovalStatus(ApprovalStatus.APPROVED);
        return restaurant;
    }

    private MenuItem menuItem(long id, Restaurant restaurant, String name, String price) {
        MenuCategory category = withId(new MenuCategory(restaurant, "Menu", 0), id + 1000);
        return withId(new MenuItem(category, name, new BigDecimal(price)), id);
    }

    private static AddCartItemRequest add(MenuItem item, int quantity, boolean replaceCart) {
        return new AddCartItemRequest(item.getId(), quantity, replaceCart);
    }

    /** A cart that already holds the given dish, from that dish's restaurant. */
    private Cart cartWith(MenuItem item, int quantity) {
        Cart cart = withId(new Cart(customer), 50L);
        cart.setRestaurant(item.getCategory().getRestaurant());
        cart.addItem(new CartItem(cart, item, quantity));
        return cart;
    }

    private void loggedInWithoutCart() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.findByUserId(5L)).thenReturn(Optional.empty());
        when(cartRepository.save(any(Cart.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void loggedInWith(Cart cart) {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.findByUserId(5L)).thenReturn(Optional.of(cart));
    }

    // ---- reading ----

    @Test
    void customerWithoutACartSeesAnEmptyOne() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.findByUserId(5L)).thenReturn(Optional.empty());

        CartResponse cart = cartService.getCart(EMAIL);

        assertThat(cart.items()).isEmpty();
        assertThat(cart.restaurantId()).isNull();
        assertThat(cart.subtotal()).isEqualByComparingTo("0");
    }

    @Test
    void cartShowsLineTotalsAndSubtotalAtCurrentPrices() {
        Cart cart = cartWith(paneer, 2);
        cart.addItem(new CartItem(cart, naan, 3));
        loggedInWith(cart);

        CartResponse response = cartService.getCart(EMAIL);

        assertThat(response.restaurantName()).isEqualTo("Spice Hub");
        assertThat(response.itemCount()).isEqualTo(5);
        assertThat(response.subtotal()).isEqualByComparingTo("480.00"); // 2 x 180 + 3 x 40
        assertThat(response.items()).extracting("name").containsExactly("Naan", "Paneer Tikka");
    }

    // ---- the one-restaurant rule ----

    @Test
    void firstItemCreatesTheCartAndPinsItToThatRestaurant() {
        loggedInWithoutCart();
        when(menuItemRepository.findById(100L)).thenReturn(Optional.of(paneer));

        CartResponse response = cartService.addItem(EMAIL, add(paneer, 2, false));

        assertThat(response.restaurantId()).isEqualTo(1L);
        assertThat(response.items()).hasSize(1);
        assertThat(response.subtotal()).isEqualByComparingTo("360.00");
    }

    @Test
    void secondItemFromTheSameRestaurantIsAdded() {
        Cart cart = cartWith(paneer, 1);
        loggedInWith(cart);
        when(menuItemRepository.findById(101L)).thenReturn(Optional.of(naan));

        CartResponse response = cartService.addItem(EMAIL, add(naan, 2, false));

        assertThat(response.items()).hasSize(2);
        assertThat(response.restaurantId()).isEqualTo(1L);
    }

    @Test
    void addingTheSameItemAgainRaisesItsQuantity() {
        Cart cart = cartWith(paneer, 2);
        loggedInWith(cart);
        when(menuItemRepository.findById(100L)).thenReturn(Optional.of(paneer));

        CartResponse response = cartService.addItem(EMAIL, add(paneer, 3, false));

        assertThat(response.items()).singleElement().satisfies(line -> assertThat(line.quantity()).isEqualTo(5));
        assertThat(cart.getItems()).hasSize(1);
    }

    @Test
    void itemFromAnotherRestaurantIsRefusedAndTheCartIsLeftUntouched() {
        Cart cart = cartWith(paneer, 2);
        loggedInWith(cart);
        when(menuItemRepository.findById(200L)).thenReturn(Optional.of(dosa));

        assertThatThrownBy(() -> cartService.addItem(EMAIL, add(dosa, 1, false)))
            .isInstanceOf(CartRestaurantConflictException.class)
            .hasMessageContaining("Spice Hub")
            .hasMessageContaining("Dosa Corner");

        assertThat(cart.getRestaurant()).isSameAs(spiceHub);
        assertThat(cart.getItems()).hasSize(1);
        assertThat(cart.getItems().get(0).getQuantity()).isEqualTo(2);
    }

    @Test
    void confirmingWithReplaceCartEmptiesTheOldCartAndStartsANewOne() {
        Cart cart = cartWith(paneer, 2);
        cart.addItem(new CartItem(cart, naan, 1));
        loggedInWith(cart);
        when(menuItemRepository.findById(200L)).thenReturn(Optional.of(dosa));

        CartResponse response = cartService.addItem(EMAIL, add(dosa, 1, true));

        assertThat(response.restaurantId()).isEqualTo(2L);
        assertThat(response.items()).singleElement().satisfies(line -> assertThat(line.name()).isEqualTo("Masala Dosa"));
        assertThat(cart.getItems()).hasSize(1);
    }

    @Test
    void replaceCartDoesNothingSpecialWhenThereIsNoConflict() {
        Cart cart = cartWith(paneer, 1);
        loggedInWith(cart);
        when(menuItemRepository.findById(101L)).thenReturn(Optional.of(naan));

        CartResponse response = cartService.addItem(EMAIL, add(naan, 1, true));

        assertThat(response.items()).hasSize(2); // nothing was cleared
    }

    @Test
    void emptyCartAcceptsAnyRestaurant() {
        Cart cart = withId(new Cart(customer), 50L); // exists but empty, no restaurant
        loggedInWith(cart);
        when(menuItemRepository.findById(200L)).thenReturn(Optional.of(dosa));

        assertThat(cartService.addItem(EMAIL, add(dosa, 1, false)).restaurantId()).isEqualTo(2L);
    }

    // ---- items that can't be ordered ----

    @Test
    void unavailableItemCannotBeAdded() {
        paneer.setAvailable(false);
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(menuItemRepository.findById(100L)).thenReturn(Optional.of(paneer));

        assertThatThrownBy(() -> cartService.addItem(EMAIL, add(paneer, 1, false)))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("unavailable");
        verify(cartRepository, never()).save(any());
    }

    @Test
    void closedRestaurantCannotBeOrderedFrom() {
        spiceHub.setOpen(false);
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(menuItemRepository.findById(100L)).thenReturn(Optional.of(paneer));

        assertThatThrownBy(() -> cartService.addItem(EMAIL, add(paneer, 1, false)))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("closed");
    }

    @Test
    void itemOfUnapprovedOrInactiveRestaurantLooksLikeItDoesNotExist() {
        spiceHub.setApprovalStatus(ApprovalStatus.PENDING);
        dosaCorner.setActive(false);
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(menuItemRepository.findById(100L)).thenReturn(Optional.of(paneer));
        when(menuItemRepository.findById(200L)).thenReturn(Optional.of(dosa));

        assertThatThrownBy(() -> cartService.addItem(EMAIL, add(paneer, 1, false))).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> cartService.addItem(EMAIL, add(dosa, 1, false))).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void unknownItemIsNotFound() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(menuItemRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.addItem(EMAIL, new AddCartItemRequest(999L, 1, false)))
            .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void cannotHoldMoreThanFiftyOfOneItem() {
        Cart cart = cartWith(paneer, 48);
        loggedInWith(cart);
        when(menuItemRepository.findById(100L)).thenReturn(Optional.of(paneer));

        assertThatThrownBy(() -> cartService.addItem(EMAIL, add(paneer, 3, false)))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("50");
        assertThat(cart.getItems().get(0).getQuantity()).isEqualTo(48);
    }

    // ---- changing the cart ----

    @Test
    void updateQuantitySetsTheExactValue() {
        loggedInWith(cartWith(paneer, 2));

        CartResponse response = cartService.updateQuantity(EMAIL, 100L, 7);

        assertThat(response.items().get(0).quantity()).isEqualTo(7);
        assertThat(response.subtotal()).isEqualByComparingTo("1260.00");
    }

    @Test
    void updateQuantityOfAnItemNotInTheCartIsNotFound() {
        loggedInWith(cartWith(paneer, 2));

        assertThatThrownBy(() -> cartService.updateQuantity(EMAIL, 101L, 3)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void cannotRaiseTheQuantityOfAnItemThatIsNoLongerAvailable() {
        Cart cart = cartWith(paneer, 2);
        paneer.setAvailable(false);
        loggedInWith(cart);

        assertThatThrownBy(() -> cartService.updateQuantity(EMAIL, 100L, 3))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("no longer available");
    }

    @Test
    void removingTheLastItemFreesTheCartForAnyRestaurant() {
        Cart cart = cartWith(paneer, 2);
        loggedInWith(cart);

        CartResponse response = cartService.removeItem(EMAIL, 100L);

        assertThat(response.items()).isEmpty();
        assertThat(cart.getRestaurant()).isNull();
    }

    @Test
    void removingOneOfSeveralItemsKeepsTheRestaurant() {
        Cart cart = cartWith(paneer, 2);
        cart.addItem(new CartItem(cart, naan, 1));
        loggedInWith(cart);

        CartResponse response = cartService.removeItem(EMAIL, 100L);

        assertThat(response.items()).hasSize(1);
        assertThat(cart.getRestaurant()).isSameAs(spiceHub);
    }

    @Test
    void removingAnItemThatIsNotThereIsNotFound() {
        loggedInWith(cartWith(paneer, 2));

        assertThatThrownBy(() -> cartService.removeItem(EMAIL, 555L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void clearEmptiesTheCartAndForgetsTheRestaurant() {
        Cart cart = cartWith(paneer, 2);
        loggedInWith(cart);

        CartResponse response = cartService.clear(EMAIL);

        assertThat(response.items()).isEmpty();
        assertThat(cart.getItems()).isEmpty();
        assertThat(cart.getRestaurant()).isNull();
    }

    @Test
    void clearWithoutACartIsHarmless() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(cartRepository.findByUserId(5L)).thenReturn(Optional.empty());

        assertThat(cartService.clear(EMAIL).items()).isEmpty();
    }
}
