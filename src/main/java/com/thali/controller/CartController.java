package com.thali.controller;

import com.thali.dto.AddCartItemRequest;
import com.thali.dto.CartOfferResponse;
import com.thali.dto.CartResponse;
import com.thali.dto.QuoteResponse;
import com.thali.dto.UpdateCartItemRequest;
import com.thali.service.CartQuoteService;
import com.thali.service.CartService;
import com.thali.service.OfferService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The logged-in customer's own cart. SecurityConfig restricts /api/cart/** to CUSTOMER. */
@RestController
@RequestMapping("/api/cart")
public class CartController {

    private final CartService cartService;
    private final CartQuoteService cartQuoteService;
    private final OfferService offerService;

    public CartController(CartService cartService, CartQuoteService cartQuoteService, OfferService offerService) {
        this.cartService = cartService;
        this.cartQuoteService = cartQuoteService;
        this.offerService = offerService;
    }

    @GetMapping
    public CartResponse get(Authentication auth) {
        return cartService.getCart(auth.getName());
    }

    /** The itemized bill checkout would produce right now, optionally with a coupon. Saves nothing. */
    @GetMapping("/quote")
    public QuoteResponse quote(Authentication auth, @RequestParam(required = false) @Size(max = 40) String couponCode) {
        return cartQuoteService.quote(auth.getName(), couponCode);
    }

    /** The public offers, best first, each with what it would save on this cart or why it cannot be used yet. */
    @GetMapping("/offers")
    public List<CartOfferResponse> offers(Authentication auth) {
        return offerService.listForCart(auth.getName());
    }

    @PostMapping("/items")
    public CartResponse addItem(Authentication auth, @Valid @RequestBody AddCartItemRequest request) {
        return cartService.addItem(auth.getName(), request);
    }

    @PutMapping("/items/{menuItemId}")
    public CartResponse updateQuantity(Authentication auth, @PathVariable Long menuItemId,
                                       @Valid @RequestBody UpdateCartItemRequest request) {
        return cartService.updateQuantity(auth.getName(), menuItemId, request.quantity());
    }

    @DeleteMapping("/items/{menuItemId}")
    public CartResponse removeItem(Authentication auth, @PathVariable Long menuItemId) {
        return cartService.removeItem(auth.getName(), menuItemId);
    }

    @DeleteMapping
    public CartResponse clear(Authentication auth) {
        return cartService.clear(auth.getName());
    }
}
