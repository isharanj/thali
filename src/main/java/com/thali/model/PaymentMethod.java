package com.thali.model;

public enum PaymentMethod {
    CARD, UPI, CASH_ON_DELIVERY;

    /** Online methods go through the payment gateway (Razorpay); cash on delivery does not. */
    public boolean isOnline() {
        return this != CASH_ON_DELIVERY;
    }
}
