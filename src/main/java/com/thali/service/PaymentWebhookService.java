package com.thali.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thali.exception.BadRequestException;
import com.thali.model.PaymentWebhookEvent;
import com.thali.repository.PaymentWebhookEventRepository;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles Razorpay webhook events AFTER their signature has been verified.
 *
 * Idempotency, two layers:
 * <ol>
 *   <li>The event id is stored in payment_webhook_events (unique). A second delivery of the same event is recognised and
 *       skipped without touching anything. The row is written in the same transaction as the payment change, so it
 *       exists if and only if the change was made.</li>
 *   <li>The payment changes themselves are idempotent: recording an already-recorded payment does nothing. So even
 *       different events about one payment (payment.captured then order.paid) cannot double-process it.</li>
 * </ol>
 * If two identical deliveries race, the database's unique key lets only one commit; the controller answers the loser as a duplicate.
 */
@Service
public class PaymentWebhookService {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookService.class);

    public enum Result { PROCESSED, DUPLICATE, IGNORED }

    private final PaymentWebhookEventRepository eventRepository;
    private final PaymentService paymentService;
    private final ObjectMapper objectMapper;

    public PaymentWebhookService(PaymentWebhookEventRepository eventRepository, PaymentService paymentService, ObjectMapper objectMapper) {
        this.eventRepository = eventRepository;
        this.paymentService = paymentService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public Result handle(String eventId, byte[] rawBody) {
        if (eventRepository.existsByEventId(eventId)) {
            return Result.DUPLICATE;
        }
        JsonNode root = parse(rawBody);
        String eventType = root.path("event").asText("");

        // flush now so a duplicate that slipped past the check above fails here, before any payment is changed
        eventRepository.saveAndFlush(new PaymentWebhookEvent(eventId, eventType.isBlank() ? "unknown" : eventType));

        JsonNode payload = root.path("payload");
        return switch (eventType) {
            case "payment.captured", "order.paid" -> captured(payload.path("payment").path("entity"));
            case "payment.failed" -> failed(payload.path("payment").path("entity"));
            case "refund.processed" -> refundProcessed(payload.path("refund").path("entity"));
            default -> {
                log.info("Ignoring Razorpay event '{}' ({})", eventType, eventId);
                yield Result.IGNORED;
            }
        };
    }

    private Result captured(JsonNode payment) {
        String orderId = payment.path("order_id").asText("");
        String paymentId = payment.path("id").asText("");
        if (orderId.isBlank() || paymentId.isBlank() || !payment.path("amount").canConvertToLong()) {
            log.warn("Captured-payment event without order id, payment id or amount");
            return Result.IGNORED;
        }
        PaymentService.CaptureResult result = paymentService.recordCapturedByGatewayOrder(orderId, paymentId, payment.path("amount").asLong());
        return result == PaymentService.CaptureResult.APPLIED ? Result.PROCESSED : Result.IGNORED;
    }

    private Result failed(JsonNode payment) {
        String orderId = payment.path("order_id").asText("");
        if (orderId.isBlank()) {
            return Result.IGNORED;
        }
        boolean marked = paymentService.recordFailed(orderId, payment.path("error_description").asText(null));
        return marked ? Result.PROCESSED : Result.IGNORED;
    }

    private Result refundProcessed(JsonNode refund) {
        String paymentId = refund.path("payment_id").asText("");
        String refundId = refund.path("id").asText("");
        if (paymentId.isBlank() || refundId.isBlank()) {
            return Result.IGNORED;
        }
        return paymentService.recordRefundProcessed(paymentId, refundId) ? Result.PROCESSED : Result.IGNORED;
    }

    private JsonNode parse(byte[] rawBody) {
        try {
            return objectMapper.readTree(rawBody);
        } catch (IOException ex) {
            throw new BadRequestException("The webhook body is not valid JSON");
        }
    }
}
