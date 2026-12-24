package com.thali.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thali.exception.BusinessRuleException;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** The payment status rulebook, every pair of statuses (5 x 5), written out independently of the enum. */
class PaymentTest {

    private static final Map<PaymentStatus, Set<PaymentStatus>> ALLOWED = Map.of(
        PaymentStatus.PENDING, Set.of(PaymentStatus.PAID, PaymentStatus.FAILED, PaymentStatus.CANCELLED),
        PaymentStatus.FAILED, Set.of(PaymentStatus.PAID, PaymentStatus.CANCELLED),
        PaymentStatus.PAID, Set.of(PaymentStatus.REFUNDED),
        PaymentStatus.CANCELLED, Set.of(PaymentStatus.PAID),   // the customer paid at the very moment the order was cancelled
        PaymentStatus.REFUNDED, Set.of());

    static Stream<Arguments> everyPair() {
        return Stream.of(PaymentStatus.values()).flatMap(from ->
            Stream.of(PaymentStatus.values()).map(to -> Arguments.of(from, to)));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("everyPair")
    void statusMovesAreAllowedExactlyAsTheRulebookSays(PaymentStatus from, PaymentStatus to) {
        assertThat(from.canMoveTo(to)).isEqualTo(ALLOWED.get(from).contains(to));
    }

    @Test
    void thereAreExactlySevenAllowedMoves() {
        long allowed = Stream.of(PaymentStatus.values()).mapToLong(status -> status.allowedNext().size()).sum();

        assertThat(allowed).isEqualTo(7);
    }

    // ---- the entity enforces the rulebook ----

    private static Payment pending() {
        return new Payment(null, new BigDecimal("451.50"), PaymentMethod.UPI);
    }

    @Test
    void newPaymentIsPending() {
        assertThat(pending().getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void markPaidStoresTheGatewayPaymentIdAndClearsAnEarlierFailure() {
        Payment payment = pending();
        payment.markFailed("card declined");

        payment.markPaid("pay_123");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(payment.getTransactionReference()).isEqualTo("pay_123");
        assertThat(payment.getFailureReason()).isNull();
    }

    @Test
    void cashOnDeliveryIsPaidWithoutAGatewayId() {
        Payment cash = new Payment(null, new BigDecimal("100.00"), PaymentMethod.CASH_ON_DELIVERY);

        cash.markPaid(null);

        assertThat(cash.getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(cash.getTransactionReference()).isNull();
    }

    @Test
    void markFailedKeepsTheReasonButNeverMoreThan255Characters() {
        Payment payment = pending();

        payment.markFailed("x".repeat(400));

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(payment.getFailureReason()).hasSize(255);
    }

    @Test
    void markRefundedStoresTheRefundId() {
        Payment payment = pending();
        payment.markPaid("pay_123");

        payment.markRefunded("rfnd_9");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment.getRefundReference()).isEqualTo("rfnd_9");
        assertThat(payment.getTransactionReference()).isEqualTo("pay_123"); // the original payment stays on record
    }

    @Test
    void anUnpaidPaymentCannotBeRefunded() {
        Payment payment = pending();

        assertThatThrownBy(() -> payment.markRefunded("rfnd_1"))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessage("A payment that is PENDING cannot become REFUNDED");
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payment.getRefundReference()).isNull();
    }

    @Test
    void aRefundedPaymentIsFinal() {
        Payment payment = pending();
        payment.markPaid("pay_1");
        payment.markRefunded("rfnd_1");

        assertThatThrownBy(() -> payment.markPaid("pay_2")).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> payment.markRefunded("rfnd_2")).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(payment::markCancelled).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> payment.markFailed("late")).isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void aPaidPaymentCannotBePaidAgainOrCancelledOrFailed() {
        Payment payment = pending();
        payment.markPaid("pay_1");

        assertThatThrownBy(() -> payment.markPaid("pay_2")).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(payment::markCancelled).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> payment.markFailed("x")).isInstanceOf(BusinessRuleException.class);
        assertThat(payment.getTransactionReference()).isEqualTo("pay_1");
    }

    @Test
    void aFailedAttemptCanBeRetriedSuccessfully() {
        Payment payment = pending();
        payment.markFailed("card declined");

        payment.markPaid("pay_retry");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PAID);
    }

    @Test
    void aLateSuccessfulPaymentOnACancelledOrderIsStillRecordedSoItCanBeRefunded() {
        Payment payment = pending();
        payment.markCancelled();

        payment.markPaid("pay_late");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PAID);
    }

    @Test
    void onlyOnlineMethodsGoThroughTheGateway() {
        assertThat(PaymentMethod.CARD.isOnline()).isTrue();
        assertThat(PaymentMethod.UPI.isOnline()).isTrue();
        assertThat(PaymentMethod.CASH_ON_DELIVERY.isOnline()).isFalse();
    }
}
