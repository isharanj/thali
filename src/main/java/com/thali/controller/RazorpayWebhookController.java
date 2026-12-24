package com.thali.controller;

import com.thali.dto.WebhookAck;
import com.thali.exception.BadRequestException;
import com.thali.exception.PaymentVerificationException;
import com.thali.payment.RazorpaySignatureVerifier;
import com.thali.service.PaymentWebhookService;
import com.thali.service.PaymentWebhookService.Result;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Razorpay calls this endpoint when something happens to a payment. It is public (SecurityConfig) because Razorpay has
 * no login, so the request is accepted ONLY if its HMAC signature matches the webhook secret. The body is taken as raw
 * bytes: the signature covers the exact bytes Razorpay sent, and re-serialising parsed JSON would change them.
 */
@RestController
@RequestMapping("/api/payments/razorpay")
public class RazorpayWebhookController {

    private final RazorpaySignatureVerifier signatureVerifier;
    private final PaymentWebhookService webhookService;

    public RazorpayWebhookController(RazorpaySignatureVerifier signatureVerifier, PaymentWebhookService webhookService) {
        this.signatureVerifier = signatureVerifier;
        this.webhookService = webhookService;
    }

    @PostMapping("/webhook")
    public WebhookAck webhook(@RequestBody byte[] body,
                              @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
                              @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String eventId) {
        if (!signatureVerifier.isValidWebhookSignature(body, signature)) {
            throw new PaymentVerificationException("The webhook signature is invalid", PaymentVerificationException.INVALID_WEBHOOK_SIGNATURE);
        }
        if (eventId == null || eventId.isBlank()) {
            throw new BadRequestException("The X-Razorpay-Event-Id header is required");
        }
        Result result;
        try {
            result = webhookService.handle(eventId.trim(), body);
        } catch (DataIntegrityViolationException raceLost) {
            // Two identical deliveries arrived at the same instant; the database let only one record the event.
            result = Result.DUPLICATE;
        }
        return new WebhookAck(result.name().toLowerCase(Locale.ROOT));
    }
}
