package com.thali.payment;

import com.thali.exception.PaymentGatewayException;
import com.thali.exception.PaymentsNotConfiguredException;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Talks to Razorpay's REST API with the key id and secret as HTTP Basic credentials. Every failure becomes a
 * {@link PaymentGatewayException} whose message is safe to show; the provider's raw response is never copied into it.
 */
@Component
public class RazorpayGateway implements PaymentGateway {

    private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT = new ParameterizedTypeReference<>() { };

    private final RestClient client;
    private final RazorpayProperties properties;

    public RazorpayGateway(RestClient razorpayRestClient, RazorpayProperties properties) {
        this.client = razorpayRestClient;
        this.properties = properties;
    }

    @Override
    public GatewayOrder createOrder(long amountPaise, String receipt) {
        Map<String, Object> response = post("/orders", Map.of("amount", amountPaise, "currency", "INR", "receipt", receipt));
        return new GatewayOrder(requireText(response, "id"));
    }

    @Override
    public GatewayRefund refund(String gatewayPaymentId, long amountPaise, String receipt) {
        Map<String, Object> response = post("/payments/" + gatewayPaymentId + "/refund", Map.of("amount", amountPaise, "receipt", receipt));
        Object status = response.get("status");
        return new GatewayRefund(requireText(response, "id"), status == null ? null : status.toString());
    }

    private Map<String, Object> post(String path, Map<String, Object> body) {
        if (!properties.isConfigured()) {
            throw new PaymentsNotConfiguredException();
        }
        try {
            Map<String, Object> response = client.post()
                .uri(path)
                .headers(headers -> headers.setBasicAuth(properties.keyId(), properties.keySecret()))
                .body(body)
                .retrieve()
                .body(JSON_OBJECT);
            if (response == null) {
                throw new PaymentGatewayException("The payment provider sent an empty response", null);
            }
            return response;
        } catch (RestClientException ex) {
            // The message deliberately leaves out the provider's response body and our credentials.
            throw new PaymentGatewayException("The payment provider could not process the request", ex);
        }
    }

    private static String requireText(Map<String, Object> response, String field) {
        Object value = response.get(field);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new PaymentGatewayException("The payment provider's response had no '" + field + "'", null);
        }
        return text;
    }
}
