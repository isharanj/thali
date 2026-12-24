package com.thali.payment;

/**
 * The calls we make TO the payment provider. The rest of the application only knows this interface, which is why
 * tests can replace Razorpay with a fake and no test ever touches the network.
 * Amounts are in paise (1 rupee = 100 paise), the unit Razorpay uses.
 */
public interface PaymentGateway {

    /**
     * @param receipt our own reference for the order, shown in the Razorpay dashboard
     * @throws com.thali.exception.PaymentsNotConfiguredException if no API keys are set
     * @throws com.thali.exception.PaymentGatewayException        if the provider cannot be reached or refuses
     */
    GatewayOrder createOrder(long amountPaise, String receipt);

    /**
     * Returns the full or partial amount of a captured payment to the customer.
     *
     * @param gatewayPaymentId the provider's payment id (pay_xxx)
     */
    GatewayRefund refund(String gatewayPaymentId, long amountPaise, String receipt);
}
