package com.thali.dto;

import com.thali.model.DeliveryStatus;

/** Who is delivering an order and how far along they are. Absent on an order that has no partner yet. */
public record DeliverySummary(DeliveryStatus status, String partnerName) {
}
