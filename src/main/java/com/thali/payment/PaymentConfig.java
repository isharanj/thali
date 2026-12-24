package com.thali.payment;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(RazorpayProperties.class)
public class PaymentConfig {

    /** HTTP client for Razorpay's API. The timeouts keep a slow Razorpay from hanging a checkout. */
    @Bean
    RestClient razorpayRestClient(RestClient.Builder builder, RazorpayProperties properties) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        return builder.baseUrl(properties.baseUrl()).requestFactory(requestFactory).build();
    }
}
