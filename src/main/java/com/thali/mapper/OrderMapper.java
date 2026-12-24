package com.thali.mapper;

import com.thali.dto.DeliverySummary;
import com.thali.dto.OrderItemResponse;
import com.thali.dto.OrderResponse;
import com.thali.dto.OrderStatusHistoryResponse;
import com.thali.dto.OrderSummaryResponse;
import com.thali.dto.PaymentInfo;
import com.thali.dto.PriceBreakdown;
import com.thali.model.DeliveryAssignment;
import com.thali.model.Order;
import com.thali.model.OrderItem;
import com.thali.model.OrderStatusHistory;
import com.thali.model.Review;
import java.util.List;

public final class OrderMapper {

    private OrderMapper() {
    }

    /**
     * @param assignment null while no delivery partner has been offered the order
     * @param payment    null for orders that have no payment record
     * @param review     null while the customer has not rated the order
     */
    public static OrderResponse toResponse(Order order, List<OrderStatusHistory> history, DeliveryAssignment assignment, PaymentInfo payment,
                                           Review review) {
        return new OrderResponse(
            order.getId(),
            order.getStatus(),
            order.getRestaurant().getId(),
            order.getRestaurant().getName(),
            order.getCustomer().getFullName(),
            order.getDeliveryAddressSnapshot(),
            order.getItems().stream().map(OrderMapper::toResponse).toList(),
            toBreakdown(order),
            order.getNotes(),
            order.getCreatedAt(),
            assignment == null ? null : new DeliverySummary(assignment.getStatus(), assignment.getPartner().getFullName()),
            payment,
            history.stream().map(OrderMapper::toResponse).toList(),
            review == null ? null : ReviewMapper.toResponse(review));
    }

    public static OrderSummaryResponse toSummary(Order order) {
        return new OrderSummaryResponse(
            order.getId(),
            order.getStatus(),
            order.getRestaurant().getName(),
            order.getCustomer().getFullName(),
            order.getTotalAmount(),
            order.getCreatedAt(),
            order.getRestaurant().getImageUrl());
    }

    /** Rebuilds the bill from the amounts stored on the order, so it never changes when prices, coupons or the GST rate change later. */
    static PriceBreakdown toBreakdown(Order order) {
        var discountedSubtotal = order.getSubtotal().subtract(order.getDiscountAmount());
        var deliveryCharged = order.getDeliveryFee().subtract(order.getDeliveryDiscount());
        return new PriceBreakdown(
            order.getSubtotal(), order.getCouponCode(),
            order.getDiscountAmount(), discountedSubtotal,
            order.getDeliveryFee(), order.getDeliveryDiscount(), deliveryCharged,
            discountedSubtotal.add(deliveryCharged), order.getGstRate(), order.getGstAmount(), order.getTotalAmount());
    }

    private static OrderItemResponse toResponse(OrderItem item) {
        return new OrderItemResponse(item.getItemName(), item.getUnitPrice(), item.getQuantity(), item.getLineTotal());
    }

    private static OrderStatusHistoryResponse toResponse(OrderStatusHistory entry) {
        return new OrderStatusHistoryResponse(
            entry.getFromStatus(),
            entry.getToStatus(),
            entry.getChangedBy() == null ? null : entry.getChangedBy().getRole(),
            entry.getNote(),
            entry.getCreatedAt());
    }
}
