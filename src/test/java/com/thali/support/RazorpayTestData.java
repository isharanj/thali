package com.thali.support;

import static com.thali.support.AbstractIntegrationTest.TEST_RAZORPAY_KEY_SECRET;
import static com.thali.support.AbstractIntegrationTest.TEST_RAZORPAY_WEBHOOK_SECRET;

import com.thali.payment.RazorpaySignatureVerifier;
import java.nio.charset.StandardCharsets;

/** Builds what Razorpay would send us, signed with the TEST secrets, so tests exercise the real verification code. */
public final class RazorpayTestData {

    private RazorpayTestData() {
    }

    /** The signature Razorpay Checkout gives the browser after a successful payment. */
    public static String paymentSignature(String razorpayOrderId, String razorpayPaymentId) {
        return RazorpaySignatureVerifier.hmacHex((razorpayOrderId + "|" + razorpayPaymentId).getBytes(StandardCharsets.UTF_8), TEST_RAZORPAY_KEY_SECRET);
    }

    /** The X-Razorpay-Signature header Razorpay puts on a webhook request. */
    public static String webhookSignature(String body) {
        return RazorpaySignatureVerifier.hmacHex(body.getBytes(StandardCharsets.UTF_8), TEST_RAZORPAY_WEBHOOK_SECRET);
    }

    public static String verifyBody(String razorpayOrderId, String razorpayPaymentId) {
        return """
            {"razorpayOrderId":"%s","razorpayPaymentId":"%s","razorpaySignature":"%s"}
            """.formatted(razorpayOrderId, razorpayPaymentId, paymentSignature(razorpayOrderId, razorpayPaymentId));
    }

    public static String capturedEvent(String razorpayOrderId, String razorpayPaymentId, long amountPaise) {
        return """
            {"entity":"event","event":"payment.captured","payload":{"payment":{"entity":
              {"id":"%s","entity":"payment","order_id":"%s","amount":%d,"currency":"INR","status":"captured"}}}}
            """.formatted(razorpayPaymentId, razorpayOrderId, amountPaise);
    }

    public static String orderPaidEvent(String razorpayOrderId, String razorpayPaymentId, long amountPaise) {
        return """
            {"entity":"event","event":"order.paid","payload":{"payment":{"entity":
              {"id":"%s","entity":"payment","order_id":"%s","amount":%d,"currency":"INR","status":"captured"}},
              "order":{"entity":{"id":"%s","status":"paid"}}}}
            """.formatted(razorpayPaymentId, razorpayOrderId, amountPaise, razorpayOrderId);
    }

    public static String failedEvent(String razorpayOrderId, String razorpayPaymentId, String reason) {
        return """
            {"entity":"event","event":"payment.failed","payload":{"payment":{"entity":
              {"id":"%s","entity":"payment","order_id":"%s","status":"failed","error_description":"%s"}}}}
            """.formatted(razorpayPaymentId, razorpayOrderId, reason);
    }

    public static String refundProcessedEvent(String razorpayPaymentId, String refundId) {
        return """
            {"entity":"event","event":"refund.processed","payload":{"refund":{"entity":
              {"id":"%s","entity":"refund","payment_id":"%s","status":"processed"}}}}
            """.formatted(refundId, razorpayPaymentId);
    }
}
