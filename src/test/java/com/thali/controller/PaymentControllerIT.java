package com.thali.controller;

import static com.thali.support.RazorpayTestData.paymentSignature;
import static com.thali.support.RazorpayTestData.verifyBody;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thali.model.OrderStatus;
import com.thali.model.Payment;
import com.thali.model.PaymentStatus;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.support.AbstractIntegrationTest;
import com.thali.support.AbstractPaymentIT;
import com.thali.support.FakePaymentGateway.CreatedOrder;
import com.thali.support.FakePaymentGateway.IssuedRefund;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payments from the customer's side: checkout creates the Razorpay order, the browser reports success and the server
 * verifies it, cancelling refunds, cash on delivery. Razorpay itself is replaced by FakePaymentGateway; the
 * signatures are real HMACs computed with the test keys.
 */
@AutoConfigureMockMvc
@Transactional
class PaymentControllerIT extends AbstractPaymentIT {

    // ---------------------------------------------------------------- checkout creates the payment order

    @Test
    void onlineCheckoutOpensARazorpayOrderAndReturnsWhatCheckoutNeeds() throws Exception {
        String order = placeOrderJson("UPI");

        assertThat(gateway.createdOrders()).singleElement().satisfies((CreatedOrder created) -> {
            assertThat(created.amountPaise()).isEqualTo(TOTAL_IN_PAISE);
            assertThat(created.receipt()).startsWith("cart_");
        });
        String razorpayOrderId = razorpayOrderIdOf(order);
        assertThat(razorpayOrderId).isEqualTo(gateway.createdOrders().get(0).id());

        // the order response carries what the browser needs to open Razorpay Checkout...
        org.springframework.test.web.servlet.ResultActions detail = doGet("/api/orders/" + orderIdOf(order), customer);
        detail.andExpect(jsonPath("$.payment.method").value("UPI"))
            .andExpect(jsonPath("$.payment.status").value("PENDING"))
            .andExpect(jsonPath("$.payment.amount").value(451.5))
            .andExpect(jsonPath("$.payment.currency").value("INR"))
            .andExpect(jsonPath("$.payment.razorpayOrderId").value(razorpayOrderId))
            .andExpect(jsonPath("$.payment.razorpayKeyId").value(AbstractIntegrationTest.TEST_RAZORPAY_KEY_ID));
        // ...and never a secret
        assertThat(order).doesNotContain(AbstractIntegrationTest.TEST_RAZORPAY_KEY_SECRET)
            .doesNotContain(AbstractIntegrationTest.TEST_RAZORPAY_WEBHOOK_SECRET);
    }

    @Test
    void cardCheckoutWorksTheSameAsUpi() throws Exception {
        String order = placeOrderJson("CARD");

        assertThat(razorpayOrderIdOf(order)).startsWith("order_fake");
        assertThat(gateway.createdOrders()).hasSize(1);
    }

    @Test
    void cashOnDeliveryOpensNoRazorpayOrder() throws Exception {
        String order = placeOrderJson("CASH_ON_DELIVERY");

        assertThat(gateway.createdOrders()).isEmpty();
        doGet("/api/orders/" + orderIdOf(order), customer)
            .andExpect(jsonPath("$.payment.method").value("CASH_ON_DELIVERY"))
            .andExpect(jsonPath("$.payment.status").value("PENDING"))
            .andExpect(jsonPath("$.payment.razorpayOrderId").doesNotExist())
            .andExpect(jsonPath("$.payment.razorpayKeyId").doesNotExist());
    }

    @Test
    void ifRazorpayIsDownCheckoutFailsWith502AndNothingIsCreatedOrCleared() throws Exception {
        fillCart(customer);
        gateway.failOrderCreation(true);

        doPost("/api/orders", customer, "{\"addressId\":" + address.getId() + ",\"paymentMethod\":\"UPI\"}")
            .andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.code").value("PAYMENT_GATEWAY_ERROR"))
            .andExpect(jsonPath("$.message", containsString("Nothing was charged")))
            .andExpect(jsonPath("$.message", org.hamcrest.Matchers.not(containsString("fake gateway")))); // provider detail is not leaked

        doGet("/api/orders", customer).andExpect(jsonPath("$.content", empty()));        // no order
        doGet("/api/cart", customer).andExpect(jsonPath("$.items", hasSize(2)));         // cart untouched
        assertThat(paymentRepository.count()).isZero();
    }

    @Test
    void cashOnDeliveryStillWorksWhenRazorpayIsDown() throws Exception {
        gateway.failOrderCreation(true);

        placeOrderJson("CASH_ON_DELIVERY");
    }

    // ---------------------------------------------------------------- the browser reports "I paid"

    @Test
    void validSignatureMarksTheOrderPaid() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);

        doPost("/api/orders/" + orderId + "/payment/verify", customer, verifyBody(razorpayOrderIdOf(order), "pay_ABC123"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PAID"))
            .andExpect(jsonPath("$.razorpayOrderId").doesNotExist());   // nothing left to pay

        Payment payment = paymentRepository.findByOrderId(orderId).orElseThrow();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(payment.getTransactionReference()).isEqualTo("pay_ABC123");
        assertThat(ordersPaymentStatus(orderId)).isEqualTo("PAID");
    }

    @Test
    void forgedSignatureIsRejectedAndNothingIsPaid() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        String forged = """
            {"razorpayOrderId":"%s","razorpayPaymentId":"pay_ABC123","razorpaySignature":"%s"}
            """.formatted(razorpayOrderIdOf(order), "0".repeat(64));

        doPost("/api/orders/" + orderId + "/payment/verify", customer, forged)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_PAYMENT_SIGNATURE"));

        assertThat(paymentRepository.findByOrderId(orderId).orElseThrow().getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void aSignatureForADifferentPaymentIdIsRejected() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        String razorpayOrderId = razorpayOrderIdOf(order);
        // valid signature for pay_REAL, but the request claims pay_FAKE
        String swapped = """
            {"razorpayOrderId":"%s","razorpayPaymentId":"pay_FAKE","razorpaySignature":"%s"}
            """.formatted(razorpayOrderId, paymentSignature(razorpayOrderId, "pay_REAL"));

        doPost("/api/orders/" + orderId + "/payment/verify", customer, swapped)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_PAYMENT_SIGNATURE"));
    }

    @Test
    void aGenuinePaymentForSomeoneElsesRazorpayOrderIsRejected() throws Exception {
        String mine = placeOrderJson("UPI");
        User other = createUser("other@example.com", Role.CUSTOMER);
        String theirs = placeOrderJson(other, createAddress(other), "UPI");
        // a perfectly valid signature, but for THEIR Razorpay order, submitted against MY order
        String theirPaymentOnMyOrder = verifyBody(razorpayOrderIdOf(theirs), "pay_THEIRS");

        doPost("/api/orders/" + orderIdOf(mine) + "/payment/verify", customer, theirPaymentOnMyOrder)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("PAYMENT_ORDER_MISMATCH"));

        assertThat(paymentRepository.findByOrderId(orderIdOf(mine)).orElseThrow().getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(paymentRepository.findByOrderId(orderIdOf(theirs)).orElseThrow().getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void verifyingTheSamePaymentTwiceIsHarmless() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        String body = verifyBody(razorpayOrderIdOf(order), "pay_ABC123");

        doPost("/api/orders/" + orderId + "/payment/verify", customer, body).andExpect(status().isOk());
        doPost("/api/orders/" + orderId + "/payment/verify", customer, body)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PAID"));

        assertThat(gateway.refunds()).isEmpty();
    }

    @Test
    void aSecondDifferentPaymentOnAPaidOrderIs409() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        doPost("/api/orders/" + orderId + "/payment/verify", customer, verifyBody(razorpayOrderIdOf(order), "pay_FIRST")).andExpect(status().isOk());

        doPost("/api/orders/" + orderId + "/payment/verify", customer, verifyBody(razorpayOrderIdOf(order), "pay_SECOND"))
            .andExpect(status().isConflict());

        assertThat(paymentRepository.findByOrderId(orderId).orElseThrow().getTransactionReference()).isEqualTo("pay_FIRST");
    }

    @Test
    void cashOnDeliveryHasNothingToVerify() throws Exception {
        String order = placeOrderJson("CASH_ON_DELIVERY");

        doPost("/api/orders/" + orderIdOf(order) + "/payment/verify", customer, verifyBody("order_x", "pay_x"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("paid on delivery")));
    }

    @Test
    void verifyInputIsValidated() throws Exception {
        String order = placeOrderJson("UPI");

        doPost("/api/orders/" + orderIdOf(order) + "/payment/verify", customer, "{}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details", hasItem("razorpayOrderId: must not be blank")))
            .andExpect(jsonPath("$.details", hasItem("razorpayPaymentId: must not be blank")))
            .andExpect(jsonPath("$.details", hasItem("razorpaySignature: must not be blank")));
    }

    @Test
    void onlyTheCustomerWhoOwnsTheOrderCanVerifyItsPayment() throws Exception {
        String order = placeOrderJson("UPI");
        String url = "/api/orders/" + orderIdOf(order) + "/payment/verify";
        String body = verifyBody(razorpayOrderIdOf(order), "pay_ABC123");

        doPost(url, null, body).andExpect(status().isUnauthorized());
        doPost(url, owner, body).andExpect(status().isForbidden());
        doPost(url, createUser("rider@example.com", Role.DELIVERY_PARTNER), body).andExpect(status().isForbidden());
        doPost(url, createUser("other@example.com", Role.CUSTOMER), body).andExpect(status().isNotFound()); // someone else's order
        doPost("/api/orders/999999/payment/verify", customer, body).andExpect(status().isNotFound());
        assertThat(paymentRepository.findByOrderId(orderIdOf(order)).orElseThrow().getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    // ---------------------------------------------------------------- an unpaid online order is not cooked

    @Test
    void restaurantCannotAcceptAnOnlineOrderUntilItIsPaid() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);

        doPost("/api/owner/orders/" + orderId + "/accept", owner, "{}")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("Waiting for the customer's payment")));
        assertThat(orderRepository.findById(orderId).orElseThrow().getStatus()).isEqualTo(OrderStatus.PLACED);

        doPost("/api/orders/" + orderId + "/payment/verify", customer, verifyBody(razorpayOrderIdOf(order), "pay_ABC123")).andExpect(status().isOk());

        doPost("/api/owner/orders/" + orderId + "/accept", owner, "{}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ACCEPTED"))
            .andExpect(jsonPath("$.payment.status").value("PAID"));
    }

    @Test
    void cashOnDeliveryOrdersCanBeAcceptedImmediately() throws Exception {
        long orderId = orderIdOf(placeOrderJson("CASH_ON_DELIVERY"));

        doPost("/api/owner/orders/" + orderId + "/accept", owner, "{}").andExpect(status().isOk());
    }

    @Test
    void restaurantCanStillRejectAnUnpaidOnlineOrder() throws Exception {
        long orderId = orderIdOf(placeOrderJson("UPI"));

        doPost("/api/owner/orders/" + orderId + "/reject", owner, "{}").andExpect(status().isOk());
        assertThat(gateway.refunds()).isEmpty(); // nothing was paid, so nothing to refund
    }

    // ---------------------------------------------------------------- cancelling

    @Test
    void cancellingAnUnpaidOnlineOrderCancelsThePaymentWithoutARefund() throws Exception {
        long orderId = orderIdOf(placeOrderJson("UPI"));

        doPost("/api/orders/" + orderId + "/cancel", customer, "{}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"))
            .andExpect(jsonPath("$.payment.status").value("CANCELLED"))
            .andExpect(jsonPath("$.payment.razorpayOrderId").doesNotExist()); // no longer payable

        assertThat(gateway.refunds()).isEmpty();
    }

    @Test
    void cancellingAPaidOrderRefundsTheFullAmountExactlyOnce() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        doPost("/api/orders/" + orderId + "/payment/verify", customer, verifyBody(razorpayOrderIdOf(order), "pay_ABC123")).andExpect(status().isOk());

        doPost("/api/orders/" + orderId + "/cancel", customer, "{\"reason\":\"changed my mind\"}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"))
            .andExpect(jsonPath("$.payment.status").value("REFUNDED"));

        assertThat(gateway.refunds()).singleElement().satisfies((IssuedRefund refund) -> {
            assertThat(refund.paymentId()).isEqualTo("pay_ABC123");
            assertThat(refund.amountPaise()).isEqualTo(TOTAL_IN_PAISE);
        });
        Payment payment = paymentRepository.findByOrderId(orderId).orElseThrow();
        assertThat(payment.getRefundReference()).isEqualTo(gateway.refunds().get(0).id());

        // cancelling again is refused by the order state machine, so no second refund can happen
        doPost("/api/orders/" + orderId + "/cancel", customer, "{}").andExpect(status().isConflict());
        assertThat(gateway.refunds()).hasSize(1);
    }

    @Test
    void customerCanStillCancelAfterTheRestaurantAcceptedAndGetsTheirMoneyBack() throws Exception {
        String order = placeOrderJson("CARD");
        long orderId = orderIdOf(order);
        doPost("/api/orders/" + orderId + "/payment/verify", customer, verifyBody(razorpayOrderIdOf(order), "pay_ABC123")).andExpect(status().isOk());
        doPost("/api/owner/orders/" + orderId + "/accept", owner, "{}").andExpect(status().isOk());

        doPost("/api/orders/" + orderId + "/cancel", customer, "{}").andExpect(status().isOk());

        assertThat(gateway.refunds()).hasSize(1);
        assertThat(ordersPaymentStatus(orderId)).isEqualTo("REFUNDED");
    }

    @Test
    void whenTheRestaurantRejectsAPaidOrderTheCustomerIsRefunded() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        doPost("/api/orders/" + orderId + "/payment/verify", customer, verifyBody(razorpayOrderIdOf(order), "pay_ABC123")).andExpect(status().isOk());

        doPost("/api/owner/orders/" + orderId + "/reject", owner, "{\"reason\":\"out of paneer\"}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.payment.status").value("REFUNDED"));

        assertThat(gateway.refunds()).singleElement().satisfies((IssuedRefund refund) -> assertThat(refund.amountPaise()).isEqualTo(TOTAL_IN_PAISE));
    }

    @Test
    void ifRazorpayRefusesTheRefundTheOrderIsNotCancelledAndNothingChanges() throws Exception {
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        doPost("/api/orders/" + orderId + "/payment/verify", customer, verifyBody(razorpayOrderIdOf(order), "pay_ABC123")).andExpect(status().isOk());
        gateway.failRefunds(true);

        doPost("/api/orders/" + orderId + "/cancel", customer, "{}")
            .andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.code").value("PAYMENT_GATEWAY_ERROR"));

        // not "cancelled but not refunded": the order is untouched and the customer can simply try again
        assertThat(orderRepository.findById(orderId).orElseThrow().getStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(paymentRepository.findByOrderId(orderId).orElseThrow().getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(orderStatusHistoryRepository.findByOrderIdOrderByCreatedAtAscIdAsc(orderId)).hasSize(1); // only "placed"

        gateway.failRefunds(false);
        doPost("/api/orders/" + orderId + "/cancel", customer, "{}").andExpect(status().isOk()).andExpect(jsonPath("$.payment.status").value("REFUNDED"));
        assertThat(gateway.refunds()).hasSize(1);
    }

    // ---------------------------------------------------------------- cash on delivery

    @Test
    void cashOnDeliveryIsMarkedPaidWhenThePartnerDeliversIt() throws Exception {
        User rider = createOnDutyPartner("rider@example.com", "18.5304", "73.8567");
        long orderId = orderIdOf(placeOrderJson("CASH_ON_DELIVERY"));
        doPost("/api/owner/orders/" + orderId + "/accept", owner, "{}").andExpect(status().isOk());
        doPost("/api/owner/orders/" + orderId + "/start-preparing", owner, "{}").andExpect(status().isOk());

        for (String step : new String[] {"accept", "pick-up"}) {
            doPost("/api/delivery/orders/" + orderId + "/" + step, rider, "").andExpect(status().isOk());
            assertThat(ordersPaymentStatus(orderId)).as("after %s", step).isEqualTo("PENDING"); // cash not collected yet
        }

        doPost("/api/delivery/orders/" + orderId + "/deliver", rider, "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("DELIVERED"))
            .andExpect(jsonPath("$.payment.status").value("PAID"));
        assertThat(gateway.refunds()).isEmpty();
    }

    @Test
    void cancellingACashOnDeliveryOrderCancelsItsPayment() throws Exception {
        long orderId = orderIdOf(placeOrderJson("CASH_ON_DELIVERY"));

        doPost("/api/orders/" + orderId + "/cancel", customer, "{}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.payment.status").value("CANCELLED"));
        assertThat(gateway.refunds()).isEmpty();
    }

    @Test
    void anOnlinePaymentIsLeftAloneWhenTheOrderIsDelivered() throws Exception {
        User rider = createOnDutyPartner("rider@example.com", "18.5304", "73.8567");
        String order = placeOrderJson("UPI");
        long orderId = orderIdOf(order);
        doPost("/api/orders/" + orderId + "/payment/verify", customer, verifyBody(razorpayOrderIdOf(order), "pay_ABC123")).andExpect(status().isOk());
        doPost("/api/owner/orders/" + orderId + "/accept", owner, "{}").andExpect(status().isOk());
        doPost("/api/owner/orders/" + orderId + "/start-preparing", owner, "{}").andExpect(status().isOk());
        for (String step : new String[] {"accept", "pick-up", "deliver"}) {
            doPost("/api/delivery/orders/" + orderId + "/" + step, rider, "").andExpect(status().isOk());
        }

        Payment payment = paymentRepository.findByOrderId(orderId).orElseThrow();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(payment.getTransactionReference()).isEqualTo("pay_ABC123");
    }
}
