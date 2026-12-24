package com.thali.controller;

import static com.thali.support.RazorpayTestData.capturedEvent;
import static com.thali.support.RazorpayTestData.failedEvent;
import static com.thali.support.RazorpayTestData.orderPaidEvent;
import static com.thali.support.RazorpayTestData.refundProcessedEvent;
import static com.thali.support.RazorpayTestData.verifyBody;
import static com.thali.support.RazorpayTestData.webhookSignature;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thali.model.OrderStatus;
import com.thali.model.Payment;
import com.thali.model.PaymentStatus;
import com.thali.payment.RazorpaySignatureVerifier;
import com.thali.support.AbstractIntegrationTest;
import com.thali.support.AbstractPaymentIT;
import com.thali.support.RazorpayTestData;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * The webhook endpoint with real HMAC signatures. Key points: no login is needed (Razorpay has none) but the signature
 * is mandatory; and delivering the same event twice must not process it twice.
 */
@AutoConfigureMockMvc
@Transactional
class RazorpayWebhookControllerIT extends AbstractPaymentIT {

    private static final String URL = "/api/payments/razorpay/webhook";

    /** Sends the body exactly as given, signed correctly, the way Razorpay does. */
    private ResultActions webhook(String body, String eventId) throws Exception {
        return mockMvc.perform(post(URL)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body)
            .header("X-Razorpay-Signature", webhookSignature(body))
            .header("X-Razorpay-Event-Id", eventId));
    }

    private Payment paymentOf(long orderId) {
        return paymentRepository.findByOrderId(orderId).orElseThrow();
    }

    // ---------------------------------------------------------------- the happy path

    @Test
    void capturedEventMarksTheOrderPaidWithoutAnyLogin() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);

        webhook(capturedEvent(razorpayOrderIdOf(order), "pay_WEBHOOK1", TOTAL_IN_PAISE), "evt_1")   // no Authorization header at all
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("processed"));

        assertThat(paymentOf(orderId).getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(paymentOf(orderId).getTransactionReference()).isEqualTo("pay_WEBHOOK1");
        assertThat(ordersPaymentStatus(orderId)).isEqualTo("PAID");
    }

    @Test
    void thePaidOrderCanThenBeAcceptedByTheRestaurant() throws Exception {
        String order = placeOrderJson("CARD");
        long orderId = orderIdOf(order);
        webhook(capturedEvent(razorpayOrderIdOf(order), "pay_1", TOTAL_IN_PAISE), "evt_1").andExpect(status().isOk());

        doPost("/api/owner/orders/" + orderId + "/accept", owner, "{}").andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- idempotency: the same event twice

    @Test
    void theSameEventDeliveredTwiceIsProcessedOnce() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        String body = capturedEvent(razorpayOrderIdOf(order), "pay_ONCE", TOTAL_IN_PAISE);

        webhook(body, "evt_same").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("processed"));
        webhook(body, "evt_same").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("duplicate"));

        assertThat(webhookEventRepository.existsByEventId("evt_same")).isTrue();
        assertThat(webhookEventRepository.count()).isEqualTo(1);       // recorded once
        assertThat(paymentOf(orderId).getStatus()).isEqualTo(PaymentStatus.PAID);
    }

    @Test
    void aDuplicateOfAMoneyMovingEventDoesNotMoveMoneyTwice() throws Exception {
        // The order was cancelled before the customer's payment arrived. The captured event must trigger ONE refund,
        // however many times Razorpay delivers it.
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        doPost("/api/orders/" + orderId + "/cancel", customer, "{}").andExpect(status().isOk());
        String body = capturedEvent(razorpayOrderIdOf(order), "pay_LATE", TOTAL_IN_PAISE);

        webhook(body, "evt_late").andExpect(jsonPath("$.status").value("processed"));
        webhook(body, "evt_late").andExpect(jsonPath("$.status").value("duplicate"));
        webhook(body, "evt_late").andExpect(jsonPath("$.status").value("duplicate"));

        assertThat(gateway.refunds()).hasSize(1);
        assertThat(gateway.refunds().get(0).paymentId()).isEqualTo("pay_LATE");
        assertThat(gateway.refunds().get(0).amountPaise()).isEqualTo(TOTAL_IN_PAISE);
        assertThat(paymentOf(orderId).getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(webhookEventRepository.count()).isEqualTo(1);
    }

    @Test
    void twoDifferentEventsAboutTheSamePaymentStillHaveOneEffect() throws Exception {
        // Razorpay sends both payment.captured and order.paid for one payment, with different event ids.
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        String razorpayOrderId = razorpayOrderIdOf(order);

        webhook(capturedEvent(razorpayOrderId, "pay_X", TOTAL_IN_PAISE), "evt_captured").andExpect(jsonPath("$.status").value("processed"));
        webhook(orderPaidEvent(razorpayOrderId, "pay_X", TOTAL_IN_PAISE), "evt_order_paid").andExpect(jsonPath("$.status").value("ignored"));

        assertThat(paymentOf(orderId).getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(paymentOf(orderId).getTransactionReference()).isEqualTo("pay_X");
        assertThat(webhookEventRepository.count()).isEqualTo(2);       // both events are on record, only one changed anything
        assertThat(gateway.refunds()).isEmpty();
    }

    @Test
    void theWebhookAndTheBrowserBothReportingTheSamePaymentIsHarmless() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        String razorpayOrderId = razorpayOrderIdOf(order);

        webhook(capturedEvent(razorpayOrderId, "pay_BOTH", TOTAL_IN_PAISE), "evt_1").andExpect(jsonPath("$.status").value("processed"));
        doPost("/api/orders/" + orderId + "/payment/verify", customer, verifyBody(razorpayOrderId, "pay_BOTH"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PAID"));

        assertThat(paymentOf(orderId).getTransactionReference()).isEqualTo("pay_BOTH");
        assertThat(gateway.refunds()).isEmpty();
    }

    @Test
    void aBrowserReportFirstThenTheWebhookIsAlsoHarmless() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        String razorpayOrderId = razorpayOrderIdOf(order);

        doPost("/api/orders/" + orderId + "/payment/verify", customer, verifyBody(razorpayOrderId, "pay_BOTH")).andExpect(status().isOk());
        webhook(capturedEvent(razorpayOrderId, "pay_BOTH", TOTAL_IN_PAISE), "evt_1").andExpect(jsonPath("$.status").value("ignored"));

        assertThat(paymentOf(orderId).getStatus()).isEqualTo(PaymentStatus.PAID);
    }

    // ---------------------------------------------------------------- the signature is mandatory

    @Test
    void missingSignatureIsRejectedAndNothingChanges() throws Exception {
        String order = placeOrderJson("UPI");
        String body = capturedEvent(razorpayOrderIdOf(order), "pay_1", TOTAL_IN_PAISE);

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body).header("X-Razorpay-Event-Id", "evt_1"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_WEBHOOK_SIGNATURE"));

        assertThat(paymentOf(orderIdOf(order)).getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(webhookEventRepository.count()).isZero();
    }

    @Test
    void wrongSignatureIsRejectedAndNothingChanges() throws Exception {
        String order = placeOrderJson("UPI");
        String body = capturedEvent(razorpayOrderIdOf(order), "pay_1", TOTAL_IN_PAISE);

        for (String badSignature : new String[] {"0".repeat(64), "not-hex", " ", webhookSignature(body + " ")}) {
            mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body)
                    .header("X-Razorpay-Signature", badSignature).header("X-Razorpay-Event-Id", "evt_1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_WEBHOOK_SIGNATURE"));
        }
        assertThat(paymentOf(orderIdOf(order)).getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(webhookEventRepository.count()).isZero();
    }

    @Test
    void aBodyAlteredAfterSigningIsRejected() throws Exception {
        String order = placeOrderJson("UPI");
        String honest = capturedEvent(razorpayOrderIdOf(order), "pay_1", 100);   // the real event was for 1.00 rupee
        String tampered = capturedEvent(razorpayOrderIdOf(order), "pay_1", TOTAL_IN_PAISE); // attacker claims the full amount

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(tampered)
                .header("X-Razorpay-Signature", webhookSignature(honest)).header("X-Razorpay-Event-Id", "evt_1"))
            .andExpect(status().isBadRequest());

        assertThat(paymentOf(orderIdOf(order)).getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void theKeySecretCannotSignAWebhook() throws Exception {
        String order = placeOrderJson("UPI");
        String body = capturedEvent(razorpayOrderIdOf(order), "pay_1", TOTAL_IN_PAISE);
        // a perfectly formed HMAC of the body, but made with the API KEY secret instead of the webhook secret
        String signedWithTheWrongSecret = RazorpaySignatureVerifier.hmacHex(
            body.getBytes(StandardCharsets.UTF_8), AbstractIntegrationTest.TEST_RAZORPAY_KEY_SECRET);

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-Razorpay-Signature", signedWithTheWrongSecret).header("X-Razorpay-Event-Id", "evt_1"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void missingEventIdIsABadRequest() throws Exception {
        String body = capturedEvent("order_x", "pay_1", 100);

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body).header("X-Razorpay-Signature", webhookSignature(body)))
            .andExpect(status().isBadRequest());
        assertThat(webhookEventRepository.count()).isZero();
    }

    @Test
    void aSignedBodyThatIsNotJsonIsABadRequestAndIsNotRecorded() throws Exception {
        webhook("this is not json", "evt_1").andExpect(status().isBadRequest());

        assertThat(webhookEventRepository.count()).isZero();
    }

    @Test
    void onlyPostIsAccepted() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().is4xxClientError());
    }

    // ---------------------------------------------------------------- amounts and unknown things

    @Test
    void aPaymentForTheWrongAmountNeverMarksTheOrderPaid() throws Exception {
        String order = placeOrderJson("UPI");

        webhook(capturedEvent(razorpayOrderIdOf(order), "pay_1", TOTAL_IN_PAISE - 1), "evt_1")
            .andExpect(status().isOk())                       // acknowledged, so Razorpay stops retrying...
            .andExpect(jsonPath("$.status").value("ignored")); // ...but nothing was done

        assertThat(paymentOf(orderIdOf(order)).getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void aPaymentForAnUnknownRazorpayOrderIsAcknowledgedAndIgnored() throws Exception {
        webhook(capturedEvent("order_DoesNotExist", "pay_1", 100), "evt_1")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ignored"));
    }

    @Test
    void unknownEventTypesAreAcknowledgedAndRecorded() throws Exception {
        webhook("{\"event\":\"subscription.charged\",\"payload\":{}}", "evt_x")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ignored"));

        assertThat(webhookEventRepository.existsByEventId("evt_x")).isTrue();
    }

    // ---------------------------------------------------------------- failed attempts and retries

    @Test
    void aFailedAttemptIsShownWithItsReasonAndThePaymentCanBeRetried() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        String razorpayOrderId = razorpayOrderIdOf(order);

        webhook(failedEvent(razorpayOrderId, "pay_TRY1", "Card declined by the bank"), "evt_failed")
            .andExpect(jsonPath("$.status").value("processed"));

        doGet("/api/orders/" + orderId, customer)
            .andExpect(jsonPath("$.payment.status").value("FAILED"))
            .andExpect(jsonPath("$.payment.failureReason").value("Card declined by the bank"))
            .andExpect(jsonPath("$.payment.razorpayOrderId").value(razorpayOrderId));   // same Razorpay order: the customer can retry
        doPost("/api/owner/orders/" + orderId + "/accept", owner, "{}").andExpect(status().isConflict());

        webhook(capturedEvent(razorpayOrderId, "pay_TRY2", TOTAL_IN_PAISE), "evt_retry_ok").andExpect(jsonPath("$.status").value("processed"));
        assertThat(paymentOf(orderId).getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(paymentOf(orderId).getTransactionReference()).isEqualTo("pay_TRY2");
        assertThat(paymentOf(orderId).getFailureReason()).isNull();
    }

    @Test
    void aFailureReportedAfterPaymentDoesNotUndoIt() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        webhook(capturedEvent(razorpayOrderIdOf(order), "pay_OK", TOTAL_IN_PAISE), "evt_1").andExpect(status().isOk());

        webhook(failedEvent(razorpayOrderIdOf(order), "pay_EARLIER_TRY", "declined"), "evt_2").andExpect(jsonPath("$.status").value("ignored"));

        assertThat(paymentOf(orderId).getStatus()).isEqualTo(PaymentStatus.PAID);
    }

    // ---------------------------------------------------------------- refunds reported by Razorpay

    @Test
    void refundProcessedMarksTheOrderRefundedEvenIfStartedFromTheRazorpayDashboard() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        webhook(capturedEvent(razorpayOrderIdOf(order), "pay_OK", TOTAL_IN_PAISE), "evt_1").andExpect(status().isOk());

        webhook(refundProcessedEvent("pay_OK", "rfnd_DASHBOARD"), "evt_2").andExpect(jsonPath("$.status").value("processed"));

        Payment payment = paymentOf(orderId);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment.getRefundReference()).isEqualTo("rfnd_DASHBOARD");
        assertThat(gateway.refunds()).isEmpty();   // we did not refund anything ourselves
    }

    @Test
    void aSecondRefundEventForTheSamePaymentChangesNothing() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        webhook(capturedEvent(razorpayOrderIdOf(order), "pay_OK", TOTAL_IN_PAISE), "evt_1").andExpect(status().isOk());
        webhook(refundProcessedEvent("pay_OK", "rfnd_1"), "evt_2").andExpect(jsonPath("$.status").value("processed"));

        webhook(refundProcessedEvent("pay_OK", "rfnd_2"), "evt_3").andExpect(jsonPath("$.status").value("ignored"));

        assertThat(paymentOf(orderId).getRefundReference()).isEqualTo("rfnd_1");
    }

    @Test
    void theRefundWeStartedOurselvesIsConfirmedByTheWebhookWithoutADoubleRefund() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        doPost("/api/orders/" + orderId + "/payment/verify", customer, verifyBody(razorpayOrderIdOf(order), "pay_OK")).andExpect(status().isOk());
        doPost("/api/orders/" + orderId + "/cancel", customer, "{}").andExpect(status().isOk());
        String ourRefundId = gateway.refunds().get(0).id();

        webhook(refundProcessedEvent("pay_OK", ourRefundId), "evt_refund_done").andExpect(jsonPath("$.status").value("ignored"));

        assertThat(gateway.refunds()).hasSize(1);
        assertThat(paymentOf(orderId).getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(paymentOf(orderId).getOrder().getStatus()).isEqualTo(OrderStatus.CANCELLED);
    }

    @Test
    void theSignatureHelperMatchesTheHeaderFormatRazorpayDocuments() {
        // 64 lowercase hex characters = a SHA-256 digest
        assertThat(RazorpayTestData.webhookSignature("{}")).matches("[0-9a-f]{64}");
    }
}
