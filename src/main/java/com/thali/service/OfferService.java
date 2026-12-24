package com.thali.service;

import com.thali.dto.CartOfferResponse;
import com.thali.dto.OfferResponse;
import com.thali.mapper.CartMapper;
import com.thali.mapper.OfferMapper;
import com.thali.model.Cart;
import com.thali.model.Coupon;
import com.thali.model.OrderStatus;
import com.thali.model.User;
import com.thali.repository.CartRepository;
import com.thali.repository.CouponRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The coupons that are advertised to customers. It adds no rules of its own: {@link CouponService} decides whether a coupon may be used
 * and {@link PriceCalculator} what it is worth, the same two that checkout asks, so an offer never promises more than the bill gives.
 */
@Service
public class OfferService {

    /** Usable ones first, biggest saving on top; then the others, the easiest to reach first. */
    private static final Comparator<CartOfferResponse> BEST_FIRST = Comparator
        .comparing(CartOfferResponse::usable, Comparator.reverseOrder())
        .thenComparing(CartOfferResponse::saving, Comparator.nullsLast(Comparator.reverseOrder()))
        .thenComparing(cartOffer -> cartOffer.offer().minOrderAmount());

    private final CouponRepository couponRepository;
    private final CartRepository cartRepository;
    private final UserService userService;
    private final CouponService couponService;
    private final PriceCalculator priceCalculator;
    private final Clock clock;

    public OfferService(CouponRepository couponRepository, CartRepository cartRepository, UserService userService,
                        CouponService couponService, PriceCalculator priceCalculator, Clock clock) {
        this.couponRepository = couponRepository;
        this.cartRepository = cartRepository;
        this.userService = userService;
        this.couponService = couponService;
        this.priceCalculator = priceCalculator;
        this.clock = clock;
    }

    /** For everyone, also without a login: the public coupons that are running now and not used up. */
    @Transactional(readOnly = true)
    public List<OfferResponse> listCurrent() {
        return currentOffers().stream().map(OfferMapper::toResponse).toList();
    }

    /** The same offers, each checked against the customer's cart. An empty cart has none. */
    @Transactional(readOnly = true)
    public List<CartOfferResponse> listForCart(String customerEmail) {
        User customer = userService.requireUser(customerEmail);
        Cart cart = cartRepository.findByUserId(customer.getId()).filter(found -> !found.getItems().isEmpty()).orElse(null);
        if (cart == null) {
            return List.of();
        }
        BigDecimal subtotal = CartMapper.toResponse(cart).subtotal();
        BigDecimal deliveryFee = cart.getRestaurant().getDeliveryFee();
        BigDecimal fullPrice = priceCalculator.calculate(subtotal, deliveryFee, null).total();

        return currentOffers().stream().map(coupon -> {
            Optional<String> reason = couponService.reasonNotUsable(coupon, customer, subtotal);
            BigDecimal saving = reason.isPresent() ? null
                : fullPrice.subtract(priceCalculator.calculate(subtotal, deliveryFee, coupon).total());
            return new CartOfferResponse(OfferMapper.toResponse(coupon), reason.isEmpty(), saving, reason.orElse(null));
        }).sorted(BEST_FIRST).toList();
    }

    private List<Coupon> currentOffers() {
        return couponRepository.findPublicOffers(LocalDateTime.now(clock), OrderStatus.CANCELLED);
    }
}
