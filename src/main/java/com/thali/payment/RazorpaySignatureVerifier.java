package com.thali.payment;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Checks that a message really comes from Razorpay (or from a checkout Razorpay completed), using HMAC-SHA256:
 * only someone who knows the secret can produce the right signature.
 *
 * <ul>
 *   <li>Payment: signature = HMAC_SHA256(razorpay_order_id + "|" + razorpay_payment_id, key secret)</li>
 *   <li>Webhook: signature = HMAC_SHA256(raw request body, webhook secret)</li>
 * </ul>
 *
 * Two safety rules: signatures are compared in constant time (so timing cannot leak the right answer), and a
 * missing secret never validates anything (an empty key would let anyone forge a signature).
 */
@Component
public class RazorpaySignatureVerifier {

    private static final String ALGORITHM = "HmacSHA256";

    private final RazorpayProperties properties;

    public RazorpaySignatureVerifier(RazorpayProperties properties) {
        this.properties = properties;
    }

    public boolean isValidPaymentSignature(String gatewayOrderId, String gatewayPaymentId, String signature) {
        if (gatewayOrderId == null || gatewayPaymentId == null) {
            return false;
        }
        return matches((gatewayOrderId + "|" + gatewayPaymentId).getBytes(StandardCharsets.UTF_8), properties.keySecret(), signature);
    }

    /** @param rawBody the request body exactly as received: re-serialising parsed JSON would change the bytes and break the signature */
    public boolean isValidWebhookSignature(byte[] rawBody, String signature) {
        if (rawBody == null) {
            return false;
        }
        return matches(rawBody, properties.webhookSecret(), signature);
    }

    private static boolean matches(byte[] data, String secret, String providedSignature) {
        if (secret == null || secret.isBlank() || providedSignature == null || providedSignature.isBlank()) {
            return false;
        }
        byte[] expected = hmacHex(data, secret).getBytes(StandardCharsets.UTF_8);
        byte[] provided = providedSignature.trim().toLowerCase().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, provided);
    }

    /** Also used by tests to produce valid signatures with the same algorithm the provider uses. */
    public static String hmacHex(byte[] data, String secret) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal(data));
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IllegalStateException("HMAC-SHA256 is not available", ex);
        }
    }
}
