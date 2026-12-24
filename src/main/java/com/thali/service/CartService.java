package com.thali.service;

import com.thali.dto.AddCartItemRequest;
import com.thali.dto.CartResponse;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.CartRestaurantConflictException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.mapper.CartMapper;
import com.thali.model.ApprovalStatus;
import com.thali.model.Cart;
import com.thali.model.CartItem;
import com.thali.model.MenuItem;
import com.thali.model.Restaurant;
import com.thali.model.User;
import com.thali.repository.CartRepository;
import com.thali.repository.MenuItemRepository;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The customer's cart. Rules:
 * <ul>
 *   <li>One cart per customer, holding items from ONE restaurant at a time.</li>
 *   <li>Adding a dish from another restaurant is refused (409, CART_RESTAURANT_CONFLICT) unless the client confirms with replaceCart=true.</li>
 *   <li>Only dishes that are available, in an approved, active, open restaurant can be added.</li>
 *   <li>At most {@value #MAX_QUANTITY_PER_ITEM} of one dish.</li>
 * </ul>
 */
@Service
public class CartService {

    static final int MAX_QUANTITY_PER_ITEM = 50;

    private final CartRepository cartRepository;
    private final MenuItemRepository menuItemRepository;
    private final UserService userService;

    public CartService(CartRepository cartRepository, MenuItemRepository menuItemRepository, UserService userService) {
        this.cartRepository = cartRepository;
        this.menuItemRepository = menuItemRepository;
        this.userService = userService;
    }

    @Transactional(readOnly = true)
    public CartResponse getCart(String customerEmail) {
        User customer = userService.requireUser(customerEmail);
        return cartRepository.findByUserId(customer.getId()).map(CartMapper::toResponse).orElseGet(CartMapper::empty);
    }

    @Transactional
    public CartResponse addItem(String customerEmail, AddCartItemRequest request) {
        User customer = userService.requireUser(customerEmail);
        MenuItem menuItem = requireOrderable(request.menuItemId());
        Restaurant restaurant = menuItem.getCategory().getRestaurant();

        Cart cart = cartRepository.findByUserId(customer.getId()).orElseGet(() -> cartRepository.save(new Cart(customer)));

        boolean holdsOtherRestaurant = !cart.getItems().isEmpty()
            && !cart.getRestaurant().getId().equals(restaurant.getId());
        if (holdsOtherRestaurant) {
            if (!request.replaceCart()) {
                throw new CartRestaurantConflictException(cart.getRestaurant().getName(), restaurant.getName());
            }
            cart.getItems().clear(); // the customer confirmed: start a fresh cart
        }
        cart.setRestaurant(restaurant);

        Optional<CartItem> existing = findLine(cart, menuItem.getId());
        int newQuantity = existing.map(CartItem::getQuantity).orElse(0) + request.quantity();
        if (newQuantity > MAX_QUANTITY_PER_ITEM) {
            throw new BusinessRuleException("You can order at most " + MAX_QUANTITY_PER_ITEM + " of one item");
        }
        if (existing.isPresent()) {
            existing.get().setQuantity(newQuantity);
        } else {
            cart.addItem(new CartItem(cart, menuItem, newQuantity));
        }
        return CartMapper.toResponse(cart);
    }

    @Transactional
    public CartResponse updateQuantity(String customerEmail, Long menuItemId, int quantity) {
        Cart cart = requireCart(customerEmail);
        CartItem line = findLine(cart, menuItemId).orElseThrow(() -> new ResourceNotFoundException("Item is not in your cart"));
        if (!line.getMenuItem().isAvailable()) {
            throw new BusinessRuleException("'" + line.getMenuItem().getName() + "' is no longer available; remove it from your cart");
        }
        line.setQuantity(quantity);
        return CartMapper.toResponse(cart);
    }

    @Transactional
    public CartResponse removeItem(String customerEmail, Long menuItemId) {
        Cart cart = requireCart(customerEmail);
        boolean removed = cart.getItems().removeIf(line -> line.getMenuItem().getId().equals(menuItemId));
        if (!removed) {
            throw new ResourceNotFoundException("Item is not in your cart");
        }
        if (cart.getItems().isEmpty()) {
            cart.setRestaurant(null); // an empty cart is free to start with any restaurant
        }
        return CartMapper.toResponse(cart);
    }

    @Transactional
    public CartResponse clear(String customerEmail) {
        User customer = userService.requireUser(customerEmail);
        cartRepository.findByUserId(customer.getId()).ifPresent(cart -> {
            cart.getItems().clear();
            cart.setRestaurant(null);
        });
        return CartMapper.empty();
    }

    private Cart requireCart(String customerEmail) {
        User customer = userService.requireUser(customerEmail);
        return cartRepository.findByUserId(customer.getId()).orElseThrow(() -> new ResourceNotFoundException("Item is not in your cart"));
    }

    private Optional<CartItem> findLine(Cart cart, Long menuItemId) {
        return cart.getItems().stream().filter(line -> line.getMenuItem().getId().equals(menuItemId)).findFirst();
    }

    /** A dish from an unapproved or switched-off restaurant is reported as "not found", exactly like a dish that doesn't exist. */
    private MenuItem requireOrderable(Long menuItemId) {
        MenuItem menuItem = menuItemRepository.findById(menuItemId)
            .orElseThrow(() -> new ResourceNotFoundException("Menu item not found"));
        Restaurant restaurant = menuItem.getCategory().getRestaurant();
        if (!restaurant.isActive() || restaurant.getApprovalStatus() != ApprovalStatus.APPROVED) {
            throw new ResourceNotFoundException("Menu item not found");
        }
        if (!restaurant.isOpen()) {
            throw new BusinessRuleException("'" + restaurant.getName() + "' is currently closed");
        }
        if (!menuItem.isAvailable()) {
            throw new BusinessRuleException("'" + menuItem.getName() + "' is currently unavailable");
        }
        return menuItem;
    }
}
