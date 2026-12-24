package com.thali.support;

import com.thali.exception.PaymentGatewayException;
import com.thali.payment.GatewayOrder;
import com.thali.payment.GatewayRefund;
import com.thali.payment.PaymentGateway;
import java.util.ArrayList;
import java.util.List;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Stands in for Razorpay in every integration test: no network, no keys, fully scriptable. It lives in the test
 * sources, so it exists only while tests run, and @Primary makes it win over the real RazorpayGateway.
 * It records what it was asked to do, so tests can check e.g. that a cancelled paid order triggered exactly one refund.
 */
@Component
@Primary
public class FakePaymentGateway implements PaymentGateway {

    public record CreatedOrder(String id, long amountPaise, String receipt) {
    }

    public record IssuedRefund(String id, String paymentId, long amountPaise) {
    }

    private final List<CreatedOrder> createdOrders = new ArrayList<>();
    private final List<IssuedRefund> refunds = new ArrayList<>();
    private boolean orderCreationFails;
    private boolean refundsFail;
    private int counter;

    @Override
    public synchronized GatewayOrder createOrder(long amountPaise, String receipt) {
        if (orderCreationFails) {
            throw new PaymentGatewayException("fake gateway: order creation is down", null);
        }
        String id = "order_fake" + (++counter);
        createdOrders.add(new CreatedOrder(id, amountPaise, receipt));
        return new GatewayOrder(id);
    }

    @Override
    public synchronized GatewayRefund refund(String gatewayPaymentId, long amountPaise, String receipt) {
        if (refundsFail) {
            throw new PaymentGatewayException("fake gateway: refunds are down", null);
        }
        String id = "rfnd_fake" + (++counter);
        refunds.add(new IssuedRefund(id, gatewayPaymentId, amountPaise));
        return new GatewayRefund(id, "processed");
    }

    public synchronized void failOrderCreation(boolean fails) {
        this.orderCreationFails = fails;
    }

    public synchronized void failRefunds(boolean fails) {
        this.refundsFail = fails;
    }

    public synchronized List<CreatedOrder> createdOrders() {
        return List.copyOf(createdOrders);
    }

    public synchronized List<IssuedRefund> refunds() {
        return List.copyOf(refunds);
    }

    public synchronized void reset() {
        createdOrders.clear();
        refunds.clear();
        orderCreationFails = false;
        refundsFail = false;
        counter = 0;
    }
}
