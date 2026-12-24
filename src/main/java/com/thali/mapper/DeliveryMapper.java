package com.thali.mapper;

import com.thali.dto.DeliveryAssignmentResponse;
import com.thali.model.DeliveryAssignment;

public final class DeliveryMapper {

    private DeliveryMapper() {
    }

    public static DeliveryAssignmentResponse toResponse(DeliveryAssignment assignment) {
        return new DeliveryAssignmentResponse(
            assignment.getId(),
            assignment.getOrder().getId(),
            assignment.getOrder().getRestaurant().getName(),
            assignment.getOrder().getDeliveryAddressSnapshot(),
            assignment.getStatus(),
            assignment.getCreatedAt(),
            assignment.getPickedUpAt(),
            assignment.getDeliveredAt());
    }
}
