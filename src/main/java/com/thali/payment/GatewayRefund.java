package com.thali.payment;

/** A refund created at the gateway; {@code id} looks like "rfnd_Abc123". */
public record GatewayRefund(String id, String status) {
}
