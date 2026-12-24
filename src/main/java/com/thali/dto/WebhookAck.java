package com.thali.dto;

/** What we answer to Razorpay: always a 200 for an event we understood, saying what we did with it. */
public record WebhookAck(String status) {
}
