package com.thali.assistant;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Assistant settings, read from environment variables (see .env.example). Without GEMINI_API_KEY the app still runs
 * and only the assistant answers 503.
 *
 * @param apiKey            private; sent to Google in a header, never to a client and never logged
 * @param messagesPerMinute how many messages one customer may send per minute
 * @param messagesPerDay    how many messages all customers together may send per day, which protects the free quota
 */
@ConfigurationProperties(prefix = "thali.assistant")
public record AssistantProperties(
    @DefaultValue("") String apiKey,
    @DefaultValue("gemini-3.5-flash-lite") String model,
    @DefaultValue("https://generativelanguage.googleapis.com/v1beta") String baseUrl,
    @DefaultValue("5") int messagesPerMinute,
    @DefaultValue("200") int messagesPerDay) {

    public boolean isConfigured() {
        return !apiKey.isBlank();
    }

    /** Never print the key, even by accident in a log line. */
    @Override
    public String toString() {
        return "AssistantProperties[apiKey=***, model=" + model + ", baseUrl=" + baseUrl
            + ", messagesPerMinute=" + messagesPerMinute + ", messagesPerDay=" + messagesPerDay + "]";
    }
}
