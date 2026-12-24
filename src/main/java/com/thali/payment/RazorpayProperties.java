package com.thali.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Razorpay settings, all read from environment variables (see .env.example):
 * RAZORPAY_KEY_ID, RAZORPAY_KEY_SECRET and RAZORPAY_WEBHOOK_SECRET. Use TEST-mode keys from the Razorpay dashboard.
 * Without them the app still runs; cash on delivery works and online payments answer 503.
 *
 * @param keyId         public; sent to the browser so Razorpay Checkout can open
 * @param keySecret     private; signs and checks payments and authenticates API calls. Never sent to a client or logged.
 * @param webhookSecret private; the secret you type in the Razorpay dashboard when you create the webhook
 */
@ConfigurationProperties(prefix = "thali.razorpay")
public record RazorpayProperties(
    @DefaultValue("") String keyId,
    @DefaultValue("") String keySecret,
    @DefaultValue("") String webhookSecret,
    @DefaultValue("https://api.razorpay.com/v1") String baseUrl) {

    public boolean isConfigured() {
        return !keyId.isBlank() && !keySecret.isBlank();
    }

    /** Never print the secrets, even by accident in a log line. */
    @Override
    public String toString() {
        return "RazorpayProperties[keyId=" + keyId + ", keySecret=***, webhookSecret=***, baseUrl=" + baseUrl + "]";
    }
}
