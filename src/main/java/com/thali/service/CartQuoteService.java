package com.thali.service;

import com.thali.dto.CartResponse;
import com.thali.dto.PriceBreakdown;
import com.thali.dto.QuoteResponse;
import com.thali.exception.BusinessRuleException;
import com.thali.mapper.CartMapper;
import com.thali.model.Cart;
import com.thali.model.Coupon;
import com.thali.model.User;
import com.thali.repository.CartRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "What would I pay?" Uses exactly the same {@link PriceCalculator} and coupon rules as checkout, so the quote
 * and the final bill agree (unless the menu or the coupon changes in between). Saves nothing and reserves nothing.
 */
@Service
public class CartQuoteService {

    private final UserService userService;
    private final CartRepository cartRepository;
    private final CouponService couponService;
    private final PriceCalculator priceCalculator;

    public CartQuoteService(UserService userService, CartRepository cartRepository,
                            CouponService couponService, PriceCalculator priceCalculator) {
        this.userService = userService;
        this.cartRepository = cartRepository;
        this.couponService = couponService;
        this.priceCalculator = priceCalculator;
    }

    /** @param couponCode optional; an invalid code is a 409 saying why */
    @Transactional(readOnly = true)
    public QuoteResponse quote(String customerEmail, String couponCode) {
        User customer = userService.requireUser(customerEmail);
        Cart cart = cartRepository.findByUserId(customer.getId())
            .filter(found -> !found.getItems().isEmpty())
            .orElseThrow(() -> new BusinessRuleException("Your cart is empty"));

        CartResponse lines = CartMapper.toResponse(cart);
        Coupon coupon = couponCode == null || couponCode.isBlank()
            ? null
            : couponService.validateForQuote(couponCode, customer, lines.subtotal());
        PriceBreakdown bill = priceCalculator.calculate(lines.subtotal(), cart.getRestaurant().getDeliveryFee(), coupon);
        return new QuoteResponse(lines.restaurantId(), lines.restaurantName(), lines.items(), bill);
    }
}
