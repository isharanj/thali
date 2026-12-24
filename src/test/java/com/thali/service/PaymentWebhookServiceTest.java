package com.thali.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thali.exception.BadRequestException;
import com.thali.model.PaymentWebhookEvent;
import com.thali.repository.PaymentWebhookEventRepository;
import com.thali.service.PaymentService.CaptureResult;
import com.thali.service.PaymentWebhookService.Result;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PaymentWebhookServiceTest {

    @Mock PaymentWebhookEventRepository eventRepository;
    @Mock PaymentService paymentService;

    private PaymentWebhookService service;

    @BeforeEach
    void setUp() {
        service = new PaymentWebhookService(eventRepository, paymentService, new ObjectMapper());
    }

    private static byte[] body(String json) {
        return json.getBytes(StandardCharsets.UTF_8);
    }

    private static final String CAPTURED = """
        {"entity":"event","event":"payment.captured","payload":{"payment":{"entity":
          {"id":"pay_Xyz","order_id":"order_Abc","amount":45150,"status":"captured"}}}}""";

    // ---- the idempotency guarantee ----

    @Test
    void anEventSeenBeforeIsSkippedWithoutTouchingAnything() {
        when(eventRepository.existsByEventId("evt_1")).thenReturn(true);

        assertThat(service.handle("evt_1", body(CAPTURED))).isEqualTo(Result.DUPLICATE);

        verifyNoInteractions(paymentService);
        verify(eventRepository, never()).saveAndFlush(any());
    }

    @Test
    void theSameEventDeliveredTwiceChangesThePaymentOnlyOnce() {
        // first delivery: unseen. After it, the event id exists, so the second delivery is a duplicate.
        when(eventRepository.existsByEventId("evt_1")).thenReturn(false, true);
        when(paymentService.recordCapturedByGatewayOrder("order_Abc", "pay_Xyz", 45150)).thenReturn(CaptureResult.APPLIED);

        assertThat(service.handle("evt_1", body(CAPTURED))).isEqualTo(Result.PROCESSED);
        assertThat(service.handle("evt_1", body(CAPTURED))).isEqualTo(Result.DUPLICATE);

        verify(paymentService).recordCapturedByGatewayOrder("order_Abc", "pay_Xyz", 45150); // exactly once
        verify(eventRepository).saveAndFlush(any(PaymentWebhookEvent.class));                // recorded exactly once
    }

    @Test
    void differentEventsAboutTheSamePaymentAreStillSafeBecauseThePaymentChangeItselfIsIdempotent() {
        when(paymentService.recordCapturedByGatewayOrder("order_Abc", "pay_Xyz", 45150))
            .thenReturn(CaptureResult.APPLIED, CaptureResult.ALREADY_RECORDED);
        String orderPaid = """
            {"event":"order.paid","payload":{"payment":{"entity":{"id":"pay_Xyz","order_id":"order_Abc","amount":45150}}}}""";

        assertThat(service.handle("evt_captured", body(CAPTURED))).isEqualTo(Result.PROCESSED);
        assertThat(service.handle("evt_order_paid", body(orderPaid))).isEqualTo(Result.IGNORED); // nothing new happened

        verify(eventRepository, org.mockito.Mockito.times(2)).saveAndFlush(any(PaymentWebhookEvent.class));
    }

    @Test
    void theEventIsRecordedBeforeThePaymentIsChanged() {
        when(paymentService.recordCapturedByGatewayOrder(anyString(), anyString(), anyLong())).thenReturn(CaptureResult.APPLIED);

        service.handle("evt_1", body(CAPTURED));

        InOrder inOrder = inOrder(eventRepository, paymentService);
        inOrder.verify(eventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
        inOrder.verify(paymentService).recordCapturedByGatewayOrder("order_Abc", "pay_Xyz", 45150);
    }

    @Test
    void theStoredEventKeepsItsIdAndType() {
        service.handle("evt_42", body(CAPTURED));

        ArgumentCaptor<PaymentWebhookEvent> saved = ArgumentCaptor.forClass(PaymentWebhookEvent.class);
        verify(eventRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getEventId()).isEqualTo("evt_42");
        assertThat(saved.getValue().getEventType()).isEqualTo("payment.captured");
    }

    // ---- each event type ----

    @Test
    void capturedEventPassesOrderPaymentAndAmountOn() {
        when(paymentService.recordCapturedByGatewayOrder("order_Abc", "pay_Xyz", 45150)).thenReturn(CaptureResult.APPLIED);

        assertThat(service.handle("evt_1", body(CAPTURED))).isEqualTo(Result.PROCESSED);
    }

    @Test
    void capturedEventThatCouldNotBeAppliedIsIgnoredNotRetried() {
        for (CaptureResult notApplied : new CaptureResult[] {CaptureResult.UNKNOWN_PAYMENT, CaptureResult.AMOUNT_MISMATCH,
            CaptureResult.OTHER_PAYMENT_ALREADY_RECORDED, CaptureResult.ALREADY_RECORDED}) {
            when(paymentService.recordCapturedByGatewayOrder(anyString(), anyString(), anyLong())).thenReturn(notApplied);

            assertThat(service.handle("evt_" + notApplied, body(CAPTURED))).as("%s", notApplied).isEqualTo(Result.IGNORED);
        }
    }

    @Test
    void failedEventPassesTheReasonOn() {
        when(paymentService.recordFailed("order_Abc", "Card declined")).thenReturn(true);
        String failed = """
            {"event":"payment.failed","payload":{"payment":{"entity":
              {"id":"pay_Xyz","order_id":"order_Abc","status":"failed","error_description":"Card declined"}}}}""";

        assertThat(service.handle("evt_f", body(failed))).isEqualTo(Result.PROCESSED);
    }

    @Test
    void failedEventForAnAlreadyHandledPaymentIsIgnored() {
        when(paymentService.recordFailed(anyString(), any())).thenReturn(false);

        assertThat(service.handle("evt_f", body("""
            {"event":"payment.failed","payload":{"payment":{"entity":{"id":"pay_1","order_id":"order_Abc"}}}}"""))).isEqualTo(Result.IGNORED);
    }

    @Test
    void refundProcessedEventPassesPaymentAndRefundIdsOn() {
        when(paymentService.recordRefundProcessed("pay_Xyz", "rfnd_1")).thenReturn(true);
        String refund = """
            {"event":"refund.processed","payload":{"refund":{"entity":{"id":"rfnd_1","payment_id":"pay_Xyz","status":"processed"}}}}""";

        assertThat(service.handle("evt_r", body(refund))).isEqualTo(Result.PROCESSED);
    }

    // ---- unknown or incomplete events are acknowledged, not failed (a non-2xx makes Razorpay retry for days) ----

    @Test
    void unknownEventTypesAreRecordedAndIgnored() {
        assertThat(service.handle("evt_x", body("{\"event\":\"subscription.charged\",\"payload\":{}}"))).isEqualTo(Result.IGNORED);

        verify(eventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
        verifyNoInteractions(paymentService);
    }

    @Test
    void eventsMissingTheirKeyFieldsAreIgnored() {
        assertThat(service.handle("evt_a", body("{\"event\":\"payment.captured\",\"payload\":{}}"))).isEqualTo(Result.IGNORED);
        assertThat(service.handle("evt_b", body("{\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_1\"}}}}")))
            .isEqualTo(Result.IGNORED); // no order id, no amount
        assertThat(service.handle("evt_c", body("{\"event\":\"payment.failed\",\"payload\":{}}"))).isEqualTo(Result.IGNORED);
        assertThat(service.handle("evt_d", body("{\"event\":\"refund.processed\",\"payload\":{}}"))).isEqualTo(Result.IGNORED);
        assertThat(service.handle("evt_e", body("{}"))).isEqualTo(Result.IGNORED);

        verifyNoInteractions(paymentService);
    }

    @Test
    void aBodyThatIsNotJsonIsABadRequestAndNothingIsRecorded() {
        assertThatThrownBy(() -> service.handle("evt_bad", body("this is not json")))
            .isInstanceOf(BadRequestException.class);

        verify(eventRepository, never()).saveAndFlush(any());
        verifyNoInteractions(paymentService);
    }
}
