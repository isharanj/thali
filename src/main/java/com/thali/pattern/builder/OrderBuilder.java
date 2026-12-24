package com.thali.pattern.builder;

import com.thali.dto.PriceBreakdown;
import com.thali.model.Address;
import com.thali.model.CartItem;
import com.thali.model.Coupon;
import com.thali.model.Order;
import com.thali.model.OrderItem;
import com.thali.model.Restaurant;
import com.thali.model.User;
import java.math.BigDecimal;
import java.util.List;

// Design pattern: Builder — an order is put together in stages (who and where, then the lines copied from the cart,
// then the price that depends on those lines), and has about fifteen fields. The builder keeps those steps readable in
// one place and refuses to hand out an order whose price was never set.
public final class OrderBuilder {

    private final Order order;
    private BigDecimal subtotal = BigDecimal.ZERO;
    private boolean priced;

    public OrderBuilder(User customer, Restaurant restaurant, String deliveryAddressSnapshot) {
        this.order = new Order(customer, restaurant, deliveryAddressSnapshot);
    }

    /** The saved address the customer picked; the text snapshot given to the constructor is what is kept on the bill. */
    public OrderBuilder deliveryAddress(Address address) {
        order.setDeliveryAddress(address);
        return this;
    }

    /** Blank notes are stored as nothing. */
    public OrderBuilder notes(String notes) {
        order.setNotes(notes == null || notes.isBlank() ? null : notes.trim());
        return this;
    }

    /** Copies each cart line as an order line, with the menu item's name and price as they are right now. */
    public OrderBuilder linesFrom(List<CartItem> cartItems) {
        for (CartItem line : cartItems) {
            OrderItem orderItem = new OrderItem(order, line.getMenuItem(), line.getQuantity());
            order.addItem(orderItem);
            subtotal = subtotal.add(orderItem.getLineTotal());
        }
        return this;
    }

    /** The food total of the lines added so far, needed to check the minimum order and the coupon before pricing. */
    public BigDecimal subtotal() {
        return subtotal;
    }

    /** @param coupon the coupon the bill used, or null */
    public OrderBuilder pricedAs(PriceBreakdown bill, Coupon coupon) {
        order.setSubtotal(bill.subtotal());
        order.setDiscountAmount(bill.discount());
        order.setDeliveryFee(bill.deliveryFee());
        order.setDeliveryDiscount(bill.deliveryDiscount());
        order.setGstRate(bill.gstRate());
        order.setGstAmount(bill.gstAmount());
        order.setTotalAmount(bill.total());
        order.setCoupon(coupon);
        order.setCouponCode(bill.couponCode());
        priced = true;
        return this;
    }

    public Order build() {
        if (order.getItems().isEmpty()) {
            throw new IllegalStateException("An order needs at least one line");
        }
        if (!priced) {
            throw new IllegalStateException("The order has no price yet: call pricedAs(...) first");
        }
        return order;
    }
}
