package com.thali.payment;

/** The payment order created at the gateway; {@code id} looks like "order_Abc123". */
public record GatewayOrder(String id) {
}
