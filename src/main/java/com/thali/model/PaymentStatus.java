package com.thali.model;

import java.util.EnumSet;
import java.util.Set;

/**
 * PENDING   : waiting for the customer to pay (online) or for the cash to be handed over (cash on delivery)
 * PAID      : money received
 * FAILED    : a payment attempt failed; the customer may try again on the same payment order
 * REFUNDED  : a paid order was cancelled and the money returned
 * CANCELLED : the order was cancelled before anything was paid
 */
public enum PaymentStatus {
    PENDING, PAID, FAILED, REFUNDED, CANCELLED;

    /**
     * The only moves allowed. CANCELLED -> PAID exists for one real case: the customer's payment completes at the
     * very moment the order is cancelled; the payment is recorded and then immediately refunded.
     */
    public Set<PaymentStatus> allowedNext() {
        return switch (this) {
            case PENDING -> EnumSet.of(PAID, FAILED, CANCELLED);
            case FAILED -> EnumSet.of(PAID, CANCELLED);
            case CANCELLED -> EnumSet.of(PAID);
            case PAID -> EnumSet.of(REFUNDED);
            case REFUNDED -> EnumSet.noneOf(PaymentStatus.class);
        };
    }

    public boolean canMoveTo(PaymentStatus next) {
        return allowedNext().contains(next);
    }
}
