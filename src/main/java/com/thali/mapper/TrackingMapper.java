package com.thali.mapper;

import com.thali.dto.MapPoint;
import com.thali.dto.RiderPosition;
import com.thali.dto.TrackingResponse;
import com.thali.model.Address;
import com.thali.model.DeliveryAssignment;
import com.thali.model.Order;
import com.thali.model.Restaurant;
import java.math.BigDecimal;

public final class TrackingMapper {

    private TrackingMapper() {
    }

    /** @param ride null unless the order is on its way */
    public static TrackingResponse toResponse(Order order, DeliveryAssignment ride) {
        Restaurant restaurant = order.getRestaurant();
        Address address = order.getDeliveryAddress();
        return new TrackingResponse(
            toPoint(restaurant.getLatitude(), restaurant.getLongitude()),
            address == null ? null : toPoint(address.getLatitude(), address.getLongitude()),
            ride == null || ride.getRiderLocatedAt() == null ? null
                : new RiderPosition(ride.getRiderLatitude(), ride.getRiderLongitude(), ride.getRiderLocatedAt()));
    }

    private static MapPoint toPoint(BigDecimal latitude, BigDecimal longitude) {
        return latitude == null || longitude == null ? null : new MapPoint(latitude, longitude);
    }
}
