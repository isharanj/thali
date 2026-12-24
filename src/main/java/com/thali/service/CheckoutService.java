package com.thali.service;

import com.thali.dto.CheckoutRequest;
import com.thali.dto.OrderResponse;
import com.thali.dto.PriceBreakdown;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.Address;
import com.thali.model.ApprovalStatus;
import com.thali.model.Cart;
import com.thali.model.CartItem;
import com.thali.model.Coupon;
import com.thali.model.Order;
import com.thali.model.Restaurant;
import com.thali.model.User;
import com.thali.pattern.builder.OrderBuilder;
import com.thali.repository.AddressRepository;
import com.thali.repository.CartRepository;
import com.thali.repository.OrderRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns the cart into an order. Everything below happens in ONE database transaction: the order and its lines,
 * the payment (and, for online methods, its Razorpay payment order), the first status-history row and emptying the cart. If any step fails, none of it is saved,
 * so there is never an order without lines, or a cleared cart without an order.
 *
 * Prices are never taken from the client: the request holds no amounts. Every price is read from the menu at the
 * moment of checkout and copied into the order lines; discount, delivery fee and GST come from {@link PriceCalculator}.
 */
@Service
public class CheckoutService {

    private final UserService userService;
    private final CartRepository cartRepository;
    private final AddressRepository addressRepository;
    private final OrderRepository orderRepository;
    private final PaymentService paymentService;
    private final OrderStatusService orderStatusService;
    private final OrderAssembler orderAssembler;
    private final CouponService couponService;
    private final PriceCalculator priceCalculator;

    public CheckoutService(UserService userService, CartRepository cartRepository, AddressRepository addressRepository,
                           OrderRepository orderRepository, PaymentService paymentService,
                           OrderStatusService orderStatusService, OrderAssembler orderAssembler,
                           CouponService couponService, PriceCalculator priceCalculator) {
        this.userService = userService;
        this.cartRepository = cartRepository;
        this.addressRepository = addressRepository;
        this.orderRepository = orderRepository;
        this.paymentService = paymentService;
        this.orderStatusService = orderStatusService;
        this.orderAssembler = orderAssembler;
        this.couponService = couponService;
        this.priceCalculator = priceCalculator;
    }

    @Transactional
    public OrderResponse checkout(String customerEmail, CheckoutRequest request) {
        User customer = userService.requireUser(customerEmail);

        // The row lock makes a double-click safe: the second request waits, then sees an empty cart.
        Cart cart = cartRepository.lockByUserId(customer.getId())
            .filter(found -> !found.getItems().isEmpty())
            .orElseThrow(() -> new BusinessRuleException("Your cart is empty"));
        Restaurant restaurant = cart.getRestaurant();
        requireOrderable(restaurant, cart.getItems());

        Address address = addressRepository.findByIdAndUserId(request.addressId(), customer.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Address not found"));

        OrderBuilder orderBuilder = new OrderBuilder(customer, restaurant, formatAddress(address))
            .deliveryAddress(address)
            .notes(request.notes())
            .linesFrom(cart.getItems());                 // copies today's name and price of each dish
        BigDecimal subtotal = orderBuilder.subtotal();
        if (subtotal.compareTo(restaurant.getMinOrderAmount()) < 0) {
            throw new BusinessRuleException("The minimum order for '" + restaurant.getName() + "' is " + restaurant.getMinOrderAmount()
                + ", your items come to " + subtotal);
        }

        // The coupon is checked against the food total and locked, so its usage limits cannot be beaten by a race.
        Coupon coupon = request.couponCode() == null || request.couponCode().isBlank()
            ? null
            : couponService.validateForCheckout(request.couponCode(), customer, subtotal);
        PriceBreakdown bill = priceCalculator.calculate(subtotal, restaurant.getDeliveryFee(), coupon);

        Order order = orderBuilder.pricedAs(bill, coupon).build();

        // Ask Razorpay first (online methods only): if it is down we stop here, with nothing written and the cart untouched.
        String gatewayOrderId = paymentService.openGatewayOrder(request.paymentMethod(), bill.total(), "cart_" + cart.getId());
        orderRepository.save(order);

        paymentService.createForOrder(order, request.paymentMethod(), gatewayOrderId);
        orderStatusService.recordPlaced(order, customer);
        if (coupon != null) {
            couponService.recordRedemption(coupon, customer, order);
        }

        cart.getItems().clear();
        cart.setRestaurant(null);

        return orderAssembler.assemble(order);
    }

    private void requireOrderable(Restaurant restaurant, List<CartItem> lines) {
        if (!restaurant.isActive() || restaurant.getApprovalStatus() != ApprovalStatus.APPROVED) {
            throw new BusinessRuleException("'" + restaurant.getName() + "' is no longer taking orders");
        }
        if (!restaurant.isOpen()) {
            throw new BusinessRuleException("'" + restaurant.getName() + "' is currently closed");
        }
        String unavailable = lines.stream()
            .filter(line -> !line.getMenuItem().isAvailable())
            .map(line -> line.getMenuItem().getName())
            .collect(Collectors.joining(", "));
        if (!unavailable.isEmpty()) {
            throw new BusinessRuleException("These items are no longer available, remove them from your cart: " + unavailable);
        }
    }

    /** "12 MG Road, Flat 4, Pune 411001": the text stored on the order, so later edits to the saved address don't rewrite history. */
    static String formatAddress(Address address) {
        return Stream.of(address.getLine1(), address.getLine2(), address.getCity() + " " + address.getPostalCode())
            .filter(part -> part != null && !part.isBlank())
            .collect(Collectors.joining(", "));
    }
}
