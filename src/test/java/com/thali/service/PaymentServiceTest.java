package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.dto.PaymentInfo;
import com.thali.dto.VerifyPaymentRequest;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.PaymentGatewayException;
import com.thali.exception.PaymentVerificationException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.Payment;
import com.thali.model.PaymentMethod;
import com.thali.model.PaymentStatus;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.payment.GatewayOrder;
import com.thali.payment.GatewayRefund;
import com.thali.payment.PaymentGateway;
import com.thali.payment.RazorpayProperties;
import com.thali.payment.RazorpaySignatureVerifier;
import com.thali.repository.OrderRepository;
import com.thali.repository.PaymentRepository;
import com.thali.service.PaymentService.CaptureResult;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final String EMAIL = "asha@example.com";
    private static final String KEY_SECRET = "test_key_secret";
    private static final RazorpayProperties PROPERTIES = new RazorpayProperties("rzp_test_key", KEY_SECRET, "hook_secret", "url");

    @Mock PaymentRepository paymentRepository;
    @Mock PaymentGateway gateway;
    @Mock OrderRepository orderRepository;
    @Mock UserService userService;

    private PaymentService service;
    private final User customer = withId(new User(EMAIL, "h", "Asha", Role.CUSTOMER), 5L);
    private Order order;

    @BeforeEach
    void setUp() {
        service = new PaymentService(paymentRepository, gateway, new RazorpaySignatureVerifier(PROPERTIES),
            orderRepository, userService, PROPERTIES);
        User owner = withId(new User("owner@example.com", "h", "Ravi", Role.RESTAURANT_OWNER), 7L);
        order = withId(new Order(customer, new Restaurant(owner, "Spice Hub", "12 MG Road", "Pune"), "4 FC Road"), 42L);
        order.setTotalAmount(new BigDecimal("451.50"));
    }

    private Payment onlinePayment() {
        Payment payment = withId(new Payment(order, new BigDecimal("451.50"), PaymentMethod.UPI), 1L);
        payment.setGatewayOrderId("order_Abc");
        return payment;
    }

    private Payment paidOnlinePayment() {
        Payment payment = onlinePayment();
        payment.markPaid("pay_Xyz");
        return payment;
    }

    private static String signature(String orderId, String paymentId) {
        return RazorpaySignatureVerifier.hmacHex((orderId + "|" + paymentId).getBytes(StandardCharsets.UTF_8), KEY_SECRET);
    }

    private static VerifyPaymentRequest validRequest() {
        return new VerifyPaymentRequest("order_Abc", "pay_Xyz", signature("order_Abc", "pay_Xyz"));
    }

    private void customerOwnsOrderAndPayment(Payment payment) {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(orderRepository.findByIdAndCustomerId(42L, 5L)).thenReturn(Optional.of(order));
        when(paymentRepository.findByOrderId(42L)).thenReturn(Optional.of(payment));
    }

    // ---------------------------------------------------------------- creating at checkout (two steps)

    @Test
    void onlineMethodOpensARazorpayOrderForTheExactAmountInPaise() {
        when(gateway.createOrder(45150, "cart_50")).thenReturn(new GatewayOrder("order_Abc"));

        String gatewayOrderId = service.openGatewayOrder(PaymentMethod.CARD, new BigDecimal("451.50"), "cart_50");

        assertThat(gatewayOrderId).isEqualTo("order_Abc");
        verify(gateway).createOrder(45150, "cart_50");
    }

    @Test
    void paiseConversionIsExactForAwkwardAmounts() {
        when(gateway.createOrder(anyLong(), anyString())).thenReturn(new GatewayOrder("order_x"));

        for (String[] amountAndPaise : new String[][] {{"0.05", "5"}, {"1.00", "100"}, {"99.99", "9999"}, {"1000.10", "100010"}, {"0.01", "1"}, {"451.50", "45150"}}) {
            service.openGatewayOrder(PaymentMethod.UPI, new BigDecimal(amountAndPaise[0]), "r");
            verify(gateway).createOrder(Long.parseLong(amountAndPaise[1]), "r");
        }
    }

    @Test
    void cashOnDeliveryOpensNoRazorpayOrder() {
        assertThat(service.openGatewayOrder(PaymentMethod.CASH_ON_DELIVERY, new BigDecimal("451.50"), "cart_50")).isNull();

        verify(gateway, never()).createOrder(anyLong(), anyString());
    }

    @Test
    void ifRazorpayIsDownTheErrorReachesTheCheckoutBeforeAnythingIsSaved() {
        when(gateway.createOrder(45150, "cart_50")).thenThrow(new PaymentGatewayException("down", null));

        assertThatThrownBy(() -> service.openGatewayOrder(PaymentMethod.UPI, new BigDecimal("451.50"), "cart_50"))
            .isInstanceOf(PaymentGatewayException.class);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void thePaymentIsRecordedPendingForTheOrdersTotalAndLinkedToTheRazorpayOrder() {
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Payment payment = service.createForOrder(order, PaymentMethod.CARD, "order_Abc");

        assertThat(payment.getGatewayOrderId()).isEqualTo("order_Abc");
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payment.getMethod()).isEqualTo(PaymentMethod.CARD);
        assertThat(payment.getAmount()).isEqualByComparingTo("451.50");
        assertThat(payment.getOrder()).isSameAs(order);
    }

    @Test
    void aCashOnDeliveryPaymentHasNoRazorpayOrder() {
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Payment payment = service.createForOrder(order, PaymentMethod.CASH_ON_DELIVERY, null);

        assertThat(payment.getGatewayOrderId()).isNull();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        verify(gateway, never()).createOrder(anyLong(), anyString());
    }

    // ---------------------------------------------------------------- the customer reports "I paid"

    @Test
    void validSignatureMarksThePaymentPaidWithRazorpaysPaymentId() {
        Payment payment = onlinePayment();
        customerOwnsOrderAndPayment(payment);

        PaymentInfo info = service.verifyCustomerPayment(EMAIL, 42L, validRequest());

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(payment.getTransactionReference()).isEqualTo("pay_Xyz");
        assertThat(info.status()).isEqualTo(PaymentStatus.PAID);
        assertThat(info.razorpayOrderId()).isNull();   // nothing left to pay, so no Checkout details are handed out
        assertThat(info.razorpayKeyId()).isNull();
    }

    @Test
    void aWrongSignatureIsRefusedAndThePaymentStaysPending() {
        Payment payment = onlinePayment();
        customerOwnsOrderAndPayment(payment);
        VerifyPaymentRequest forged = new VerifyPaymentRequest("order_Abc", "pay_Xyz", signature("order_Abc", "pay_SomethingElse"));

        assertThatThrownBy(() -> service.verifyCustomerPayment(EMAIL, 42L, forged))
            .isInstanceOfSatisfying(PaymentVerificationException.class,
                ex -> assertThat(ex.getCode()).isEqualTo(PaymentVerificationException.INVALID_PAYMENT_SIGNATURE));
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payment.getTransactionReference()).isNull();
    }

    @Test
    void aSignatureMadeWithoutKnowingTheSecretIsRefused() {
        customerOwnsOrderAndPayment(onlinePayment());
        String guess = RazorpaySignatureVerifier.hmacHex("order_Abc|pay_Xyz".getBytes(StandardCharsets.UTF_8), "not_the_secret");

        assertThatThrownBy(() -> service.verifyCustomerPayment(EMAIL, 42L, new VerifyPaymentRequest("order_Abc", "pay_Xyz", guess)))
            .isInstanceOf(PaymentVerificationException.class);
    }

    @Test
    void aValidPaymentForADifferentRazorpayOrderIsRefused() {
        Payment payment = onlinePayment(); // this order's Razorpay order is order_Abc
        customerOwnsOrderAndPayment(payment);
        VerifyPaymentRequest someoneElsesPayment = new VerifyPaymentRequest("order_Other", "pay_Xyz", signature("order_Other", "pay_Xyz"));

        assertThatThrownBy(() -> service.verifyCustomerPayment(EMAIL, 42L, someoneElsesPayment))
            .isInstanceOfSatisfying(PaymentVerificationException.class,
                ex -> assertThat(ex.getCode()).isEqualTo(PaymentVerificationException.PAYMENT_ORDER_MISMATCH));
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void verifyingTheSamePaymentTwiceIsHarmless() {
        Payment payment = paidOnlinePayment();
        customerOwnsOrderAndPayment(payment);

        PaymentInfo info = service.verifyCustomerPayment(EMAIL, 42L, validRequest());

        assertThat(info.status()).isEqualTo(PaymentStatus.PAID);
        assertThat(payment.getTransactionReference()).isEqualTo("pay_Xyz");
        verify(gateway, never()).refund(anyString(), anyLong(), anyString());
    }

    @Test
    void aDifferentPaymentAfterTheOrderIsPaidIsAConflict() {
        Payment payment = paidOnlinePayment(); // paid with pay_Xyz
        customerOwnsOrderAndPayment(payment);
        VerifyPaymentRequest second = new VerifyPaymentRequest("order_Abc", "pay_Second", signature("order_Abc", "pay_Second"));

        assertThatThrownBy(() -> service.verifyCustomerPayment(EMAIL, 42L, second))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("different payment");
        assertThat(payment.getTransactionReference()).isEqualTo("pay_Xyz");
    }

    @Test
    void aFailedAttemptCanBeFollowedByASuccessfulOne() {
        Payment payment = onlinePayment();
        payment.markFailed("card declined");
        customerOwnsOrderAndPayment(payment);

        service.verifyCustomerPayment(EMAIL, 42L, validRequest());

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(payment.getFailureReason()).isNull();
    }

    @Test
    void cashOnDeliveryHasNothingToVerify() {
        Payment cash = new Payment(order, new BigDecimal("451.50"), PaymentMethod.CASH_ON_DELIVERY);
        customerOwnsOrderAndPayment(cash);

        assertThatThrownBy(() -> service.verifyCustomerPayment(EMAIL, 42L, validRequest()))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("paid on delivery");
    }

    @Test
    void someoneElsesOrderAndMissingPaymentsAreNotFound() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(orderRepository.findByIdAndCustomerId(42L, 5L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.verifyCustomerPayment(EMAIL, 42L, validRequest())).isInstanceOf(ResourceNotFoundException.class);

        when(orderRepository.findByIdAndCustomerId(43L, 5L)).thenReturn(Optional.of(order));
        when(paymentRepository.findByOrderId(43L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.verifyCustomerPayment(EMAIL, 43L, validRequest())).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void aPaymentThatCompletesAfterTheOrderWasCancelledIsRecordedAndImmediatelyRefunded() {
        Payment payment = onlinePayment();
        payment.markCancelled();
        order.setStatus(OrderStatus.CANCELLED);
        customerOwnsOrderAndPayment(payment);
        when(gateway.refund("pay_Xyz", 45150, "refund_order_42")).thenReturn(new GatewayRefund("rfnd_1", "processed"));

        service.verifyCustomerPayment(EMAIL, 42L, validRequest());

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment.getTransactionReference()).isEqualTo("pay_Xyz");
        assertThat(payment.getRefundReference()).isEqualTo("rfnd_1");
    }

    // ---------------------------------------------------------------- webhook: payment captured

    @Test
    void capturedEventMarksThePaymentPaid() {
        Payment payment = onlinePayment();
        when(paymentRepository.findByGatewayOrderId("order_Abc")).thenReturn(Optional.of(payment));

        assertThat(service.recordCapturedByGatewayOrder("order_Abc", "pay_Xyz", 45150)).isEqualTo(CaptureResult.APPLIED);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(payment.getTransactionReference()).isEqualTo("pay_Xyz");
    }

    @Test
    void capturedEventTwiceChangesNothingTheSecondTime() {
        Payment payment = onlinePayment();
        when(paymentRepository.findByGatewayOrderId("order_Abc")).thenReturn(Optional.of(payment));

        assertThat(service.recordCapturedByGatewayOrder("order_Abc", "pay_Xyz", 45150)).isEqualTo(CaptureResult.APPLIED);
        assertThat(service.recordCapturedByGatewayOrder("order_Abc", "pay_Xyz", 45150)).isEqualTo(CaptureResult.ALREADY_RECORDED);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PAID);
        verify(gateway, never()).refund(anyString(), anyLong(), anyString());
    }

    @Test
    void capturedEventForUnknownRazorpayOrderIsIgnored() {
        when(paymentRepository.findByGatewayOrderId("order_Nope")).thenReturn(Optional.empty());

        assertThat(service.recordCapturedByGatewayOrder("order_Nope", "pay_1", 100)).isEqualTo(CaptureResult.UNKNOWN_PAYMENT);
    }

    @Test
    void capturedEventForTheWrongAmountNeverMarksTheOrderPaid() {
        Payment payment = onlinePayment(); // expects 45150 paise
        when(paymentRepository.findByGatewayOrderId("order_Abc")).thenReturn(Optional.of(payment));

        assertThat(service.recordCapturedByGatewayOrder("order_Abc", "pay_Xyz", 45149)).isEqualTo(CaptureResult.AMOUNT_MISMATCH);
        assertThat(service.recordCapturedByGatewayOrder("order_Abc", "pay_Xyz", 100)).isEqualTo(CaptureResult.AMOUNT_MISMATCH);
        assertThat(service.recordCapturedByGatewayOrder("order_Abc", "pay_Xyz", 45151)).isEqualTo(CaptureResult.AMOUNT_MISMATCH);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void aSecondDifferentPaymentForAnAlreadyPaidOrderIsFlaggedNotApplied() {
        Payment payment = paidOnlinePayment();
        when(paymentRepository.findByGatewayOrderId("order_Abc")).thenReturn(Optional.of(payment));

        assertThat(service.recordCapturedByGatewayOrder("order_Abc", "pay_Second", 45150)).isEqualTo(CaptureResult.OTHER_PAYMENT_ALREADY_RECORDED);
        assertThat(payment.getTransactionReference()).isEqualTo("pay_Xyz");
    }

    @Test
    void capturedEventForACancelledOrderRefundsTheMoneyAtOnce() {
        Payment payment = onlinePayment();
        payment.markCancelled();
        order.setStatus(OrderStatus.CANCELLED);
        when(paymentRepository.findByGatewayOrderId("order_Abc")).thenReturn(Optional.of(payment));
        when(gateway.refund("pay_Late", 45150, "refund_order_42")).thenReturn(new GatewayRefund("rfnd_9", "processed"));

        assertThat(service.recordCapturedByGatewayOrder("order_Abc", "pay_Late", 45150)).isEqualTo(CaptureResult.APPLIED);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        verify(gateway).refund("pay_Late", 45150, "refund_order_42");
    }

    // ---------------------------------------------------------------- webhook: failed / refund processed

    @Test
    void failedEventMarksOnlyAPendingPayment() {
        Payment pending = onlinePayment();
        when(paymentRepository.findByGatewayOrderId("order_Abc")).thenReturn(Optional.of(pending));

        assertThat(service.recordFailed("order_Abc", "Card declined")).isTrue();
        assertThat(pending.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(pending.getFailureReason()).isEqualTo("Card declined");

        assertThat(service.recordFailed("order_Abc", "again")).isFalse(); // already FAILED: ignored
        assertThat(pending.getFailureReason()).isEqualTo("Card declined");
    }

    @Test
    void aFailureReportedAfterTheOrderWasPaidDoesNotUndoThePayment() {
        Payment paid = paidOnlinePayment();
        when(paymentRepository.findByGatewayOrderId("order_Abc")).thenReturn(Optional.of(paid));

        assertThat(service.recordFailed("order_Abc", "an earlier attempt failed")).isFalse();
        assertThat(paid.getStatus()).isEqualTo(PaymentStatus.PAID);
    }

    @Test
    void failedEventForUnknownOrderIsIgnored() {
        when(paymentRepository.findByGatewayOrderId("order_Nope")).thenReturn(Optional.empty());

        assertThat(service.recordFailed("order_Nope", "x")).isFalse();
    }

    @Test
    void refundProcessedMarksAPaidPaymentRefundedAndOnlyOnce() {
        Payment paid = paidOnlinePayment();
        when(paymentRepository.findByTransactionReference("pay_Xyz")).thenReturn(Optional.of(paid));

        assertThat(service.recordRefundProcessed("pay_Xyz", "rfnd_5")).isTrue();
        assertThat(paid.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(paid.getRefundReference()).isEqualTo("rfnd_5");

        assertThat(service.recordRefundProcessed("pay_Xyz", "rfnd_6")).isFalse(); // second delivery: no change
        assertThat(paid.getRefundReference()).isEqualTo("rfnd_5");
    }

    @Test
    void refundProcessedForUnknownPaymentIsIgnored() {
        when(paymentRepository.findByTransactionReference("pay_Nope")).thenReturn(Optional.empty());

        assertThat(service.recordRefundProcessed("pay_Nope", "rfnd_1")).isFalse();
    }

    // ---------------------------------------------------------------- cancelling an order

    @Test
    void cancellingAPaidOnlineOrderRefundsTheFullAmount() {
        Payment paid = paidOnlinePayment();
        when(paymentRepository.findByOrderId(42L)).thenReturn(Optional.of(paid));
        when(gateway.refund("pay_Xyz", 45150, "refund_order_42")).thenReturn(new GatewayRefund("rfnd_1", "processed"));

        service.settleCancelledOrder(order);

        assertThat(paid.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(paid.getRefundReference()).isEqualTo("rfnd_1");
        verify(gateway).refund("pay_Xyz", 45150, "refund_order_42");
    }

    @Test
    void ifRazorpayRefusesTheRefundThePaymentStaysPaidAndTheErrorPropagates() {
        Payment paid = paidOnlinePayment();
        when(paymentRepository.findByOrderId(42L)).thenReturn(Optional.of(paid));
        when(gateway.refund(anyString(), anyLong(), anyString())).thenThrow(new PaymentGatewayException("refund refused", null));

        assertThatThrownBy(() -> service.settleCancelledOrder(order)).isInstanceOf(PaymentGatewayException.class);

        assertThat(paid.getStatus()).isEqualTo(PaymentStatus.PAID); // nothing recorded as refunded
        assertThat(paid.getRefundReference()).isNull();
    }

    @Test
    void cancellingAnUnpaidOrderJustCancelsThePaymentWithoutRefunding() {
        Payment pending = onlinePayment();
        Payment failed = onlinePayment();
        failed.markFailed("declined");
        Payment cash = new Payment(order, new BigDecimal("451.50"), PaymentMethod.CASH_ON_DELIVERY);

        for (Payment payment : new Payment[] {pending, failed, cash}) {
            when(paymentRepository.findByOrderId(42L)).thenReturn(Optional.of(payment));

            service.settleCancelledOrder(order);

            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CANCELLED);
        }
        verify(gateway, never()).refund(anyString(), anyLong(), anyString());
    }

    @Test
    void cancellingTwiceDoesNotRefundTwice() {
        Payment paid = paidOnlinePayment();
        when(paymentRepository.findByOrderId(42L)).thenReturn(Optional.of(paid));
        when(gateway.refund(anyString(), anyLong(), anyString())).thenReturn(new GatewayRefund("rfnd_1", "processed"));

        service.settleCancelledOrder(order);
        service.settleCancelledOrder(order);

        verify(gateway).refund("pay_Xyz", 45150, "refund_order_42"); // exactly once
    }

    @Test
    void cancellingAnOrderWithoutAPaymentRecordIsFine() {
        when(paymentRepository.findByOrderId(42L)).thenReturn(Optional.empty());

        service.settleCancelledOrder(order);

        verify(gateway, never()).refund(anyString(), anyLong(), anyString());
    }

    // ---------------------------------------------------------------- cash on delivery

    @Test
    void deliveringACashOnDeliveryOrderMarksItPaid() {
        Payment cash = new Payment(order, new BigDecimal("451.50"), PaymentMethod.CASH_ON_DELIVERY);
        when(paymentRepository.findByOrderId(42L)).thenReturn(Optional.of(cash));

        service.onDelivered(order);

        assertThat(cash.getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(cash.getTransactionReference()).isNull();
    }

    @Test
    void deliveringDoesNotTouchOnlinePaymentsOrAlreadyPaidCash() {
        Payment online = paidOnlinePayment();
        Payment pendingOnline = onlinePayment();
        Payment paidCash = new Payment(order, new BigDecimal("451.50"), PaymentMethod.CASH_ON_DELIVERY);
        paidCash.markPaid(null);

        for (Payment payment : new Payment[] {online, pendingOnline, paidCash}) {
            PaymentStatus before = payment.getStatus();
            when(paymentRepository.findByOrderId(42L)).thenReturn(Optional.of(payment));

            service.onDelivered(order);

            assertThat(payment.getStatus()).isEqualTo(before);
        }
    }

    // ---------------------------------------------------------------- accepting needs payment

    @Test
    void unpaidOnlineOrdersCannotBeAcceptedButPaidAndCashOnesCan() {
        Payment pending = onlinePayment();
        Payment failed = onlinePayment();
        failed.markFailed("declined");
        for (Payment unpaid : new Payment[] {pending, failed}) {
            when(paymentRepository.findByOrderId(42L)).thenReturn(Optional.of(unpaid));

            assertThatThrownBy(() -> service.requirePaidIfOnline(order))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Waiting for the customer's payment");
        }

        for (Payment fine : new Payment[] {paidOnlinePayment(), new Payment(order, new BigDecimal("451.50"), PaymentMethod.CASH_ON_DELIVERY)}) {
            when(paymentRepository.findByOrderId(42L)).thenReturn(Optional.of(fine));
            service.requirePaidIfOnline(order); // no exception
        }

        when(paymentRepository.findByOrderId(42L)).thenReturn(Optional.empty());
        service.requirePaidIfOnline(order); // no payment record: not restricted
    }

    // ---------------------------------------------------------------- what the client sees

    @Test
    void whileUnpaidTheClientGetsExactlyWhatRazorpayCheckoutNeeds() {
        PaymentInfo info = service.toInfo(onlinePayment());

        assertThat(info.razorpayOrderId()).isEqualTo("order_Abc");
        assertThat(info.razorpayKeyId()).isEqualTo("rzp_test_key");
        assertThat(info.amount()).isEqualByComparingTo("451.50");
        assertThat(info.currency()).isEqualTo("INR");
        assertThat(info.toString()).doesNotContain(KEY_SECRET); // the secret is never part of a response
    }

    @Test
    void afterAFailedAttemptTheCustomerSeesWhyAndCanTryAgain() {
        Payment failed = onlinePayment();
        failed.markFailed("Card declined");

        PaymentInfo info = service.toInfo(failed);

        assertThat(info.status()).isEqualTo(PaymentStatus.FAILED);
        assertThat(info.failureReason()).isEqualTo("Card declined");
        assertThat(info.razorpayOrderId()).isEqualTo("order_Abc"); // same Razorpay order can be retried
    }

    @Test
    void paidRefundedCancelledAndCashPaymentsHideTheCheckoutDetails() {
        Payment refunded = paidOnlinePayment();
        refunded.markRefunded("rfnd_1");
        Payment cancelled = onlinePayment();
        cancelled.markCancelled();
        Payment cash = new Payment(order, new BigDecimal("451.50"), PaymentMethod.CASH_ON_DELIVERY);

        for (Payment payment : new Payment[] {paidOnlinePayment(), refunded, cancelled, cash}) {
            PaymentInfo info = service.toInfo(payment);

            assertThat(info.razorpayOrderId()).as("%s %s", payment.getMethod(), payment.getStatus()).isNull();
            assertThat(info.razorpayKeyId()).isNull();
        }
    }
}
