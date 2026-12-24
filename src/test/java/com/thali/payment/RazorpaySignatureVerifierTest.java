package com.thali.payment;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class RazorpaySignatureVerifierTest {

    private static final String KEY_SECRET = "test_key_secret";
    private static final String WEBHOOK_SECRET = "test_webhook_secret";

    private final RazorpaySignatureVerifier verifier =
        new RazorpaySignatureVerifier(new RazorpayProperties("rzp_test_key", KEY_SECRET, WEBHOOK_SECRET, "https://api.razorpay.com/v1"));

    /** An independent HMAC-SHA256, written separately from the class under test. */
    private static String independentHmac(String data, String key) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    }

    // ---- the algorithm itself, against the published test vector (RFC 4231, test case 2) ----

    @Test
    void hmacMatchesTheStandardTestVector() {
        String hex = RazorpaySignatureVerifier.hmacHex("what do ya want for nothing?".getBytes(StandardCharsets.UTF_8), "Jefe");

        assertThat(hex).isEqualTo("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843");
    }

    @Test
    void hmacMatchesTheOtherStandardTestVector() {
        // RFC 4231, test case 1: key = 20 bytes of 0x0b, data = "Hi There"
        String key = new String(new byte[20], StandardCharsets.ISO_8859_1).replace('\0', '\u000b');
        String hex = RazorpaySignatureVerifier.hmacHex("Hi There".getBytes(StandardCharsets.UTF_8), key);

        assertThat(hex).isEqualTo("b0344c61d8db38535ca8afceaf0bf12b881dc200c9833da726e9376c2e32cff7");
    }

    @Test
    void aWebhookSignedWithTheStandardVectorIsAccepted() {
        RazorpaySignatureVerifier vectorVerifier = new RazorpaySignatureVerifier(new RazorpayProperties("id", "k", "Jefe", "url"));

        assertThat(vectorVerifier.isValidWebhookSignature("what do ya want for nothing?".getBytes(StandardCharsets.UTF_8),
            "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843")).isTrue();
    }

    // ---- payment signatures: HMAC(order_id|payment_id, key secret) ----

    @Test
    void genuinePaymentSignatureIsAccepted() throws Exception {
        String signature = independentHmac("order_Abc|pay_Xyz", KEY_SECRET);

        assertThat(verifier.isValidPaymentSignature("order_Abc", "pay_Xyz", signature)).isTrue();
    }

    @Test
    void paymentSignatureForADifferentOrderOrPaymentIsRejected() throws Exception {
        String signature = independentHmac("order_Abc|pay_Xyz", KEY_SECRET);

        assertThat(verifier.isValidPaymentSignature("order_Other", "pay_Xyz", signature)).isFalse();
        assertThat(verifier.isValidPaymentSignature("order_Abc", "pay_Other", signature)).isFalse();
        assertThat(verifier.isValidPaymentSignature("pay_Xyz", "order_Abc", signature)).isFalse(); // swapped
    }

    @Test
    void paymentSignatureMadeWithTheWrongSecretIsRejected() throws Exception {
        String forged = independentHmac("order_Abc|pay_Xyz", "attacker_guess");

        assertThat(verifier.isValidPaymentSignature("order_Abc", "pay_Xyz", forged)).isFalse();
    }

    @Test
    void theWebhookSecretCannotSignAPayment() throws Exception {
        // the two secrets are separate: leaking one does not allow forging the other kind of message
        String signedWithWebhookSecret = independentHmac("order_Abc|pay_Xyz", WEBHOOK_SECRET);

        assertThat(verifier.isValidPaymentSignature("order_Abc", "pay_Xyz", signedWithWebhookSecret)).isFalse();
    }

    @Test
    void missingPaymentPartsAreRejected() throws Exception {
        String signature = independentHmac("order_Abc|pay_Xyz", KEY_SECRET);

        assertThat(verifier.isValidPaymentSignature(null, "pay_Xyz", signature)).isFalse();
        assertThat(verifier.isValidPaymentSignature("order_Abc", null, signature)).isFalse();
        assertThat(verifier.isValidPaymentSignature("order_Abc", "pay_Xyz", null)).isFalse();
        assertThat(verifier.isValidPaymentSignature("order_Abc", "pay_Xyz", "")).isFalse();
        assertThat(verifier.isValidPaymentSignature("order_Abc", "pay_Xyz", "   ")).isFalse();
    }

    // ---- webhook signatures: HMAC(raw body, webhook secret) ----

    @Test
    void genuineWebhookSignatureIsAccepted() throws Exception {
        String body = "{\"event\":\"payment.captured\"}";

        assertThat(verifier.isValidWebhookSignature(body.getBytes(StandardCharsets.UTF_8), independentHmac(body, WEBHOOK_SECRET))).isTrue();
    }

    @Test
    void changingASingleByteOfTheBodyBreaksTheSignature() throws Exception {
        String body = "{\"event\":\"payment.captured\",\"amount\":45150}";
        String signature = independentHmac(body, WEBHOOK_SECRET);

        assertThat(verifier.isValidWebhookSignature(body.replace("45150", "45151").getBytes(StandardCharsets.UTF_8), signature)).isFalse();
        assertThat(verifier.isValidWebhookSignature((body + " ").getBytes(StandardCharsets.UTF_8), signature)).isFalse();
    }

    @Test
    void webhookSignedWithTheWrongSecretIsRejected() throws Exception {
        String body = "{\"event\":\"payment.captured\"}";

        assertThat(verifier.isValidWebhookSignature(body.getBytes(StandardCharsets.UTF_8), independentHmac(body, "attacker_guess"))).isFalse();
        assertThat(verifier.isValidWebhookSignature(body.getBytes(StandardCharsets.UTF_8), independentHmac(body, KEY_SECRET))).isFalse();
    }

    @Test
    void missingWebhookPartsAreRejected() {
        assertThat(verifier.isValidWebhookSignature(null, "abc")).isFalse();
        assertThat(verifier.isValidWebhookSignature("{}".getBytes(StandardCharsets.UTF_8), null)).isFalse();
        assertThat(verifier.isValidWebhookSignature("{}".getBytes(StandardCharsets.UTF_8), "")).isFalse();
        assertThat(verifier.isValidWebhookSignature("{}".getBytes(StandardCharsets.UTF_8), "not-hex-at-all")).isFalse();
    }

    @Test
    void uppercaseHexIsStillTheSameSignature() throws Exception {
        String body = "{}";

        assertThat(verifier.isValidWebhookSignature(body.getBytes(StandardCharsets.UTF_8), independentHmac(body, WEBHOOK_SECRET).toUpperCase())).isTrue();
    }

    // ---- the empty-secret trap ----

    @Test
    void anUnconfiguredSecretNeverValidatesAnything() {
        RazorpaySignatureVerifier unconfigured = new RazorpaySignatureVerifier(new RazorpayProperties("", "", "", "url"));
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);

        // with an empty key anyone could compute the "right" signature, so an empty key must reject everything
        assertThat(unconfigured.isValidWebhookSignature(body, "anything")).isFalse();
        assertThat(unconfigured.isValidWebhookSignature(body, "")).isFalse();
        assertThat(unconfigured.isValidPaymentSignature("order_Abc", "pay_Xyz", "anything")).isFalse();
    }

    @Test
    void theSecretsNeverAppearInTheToStringOfTheSettings() {
        String text = new RazorpayProperties("rzp_test_key", KEY_SECRET, WEBHOOK_SECRET, "url").toString();

        assertThat(text).contains("rzp_test_key").doesNotContain(KEY_SECRET).doesNotContain(WEBHOOK_SECRET);
    }
}
