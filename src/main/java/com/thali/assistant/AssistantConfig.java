package com.thali.assistant;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(AssistantProperties.class)
public class AssistantConfig {

    /** HTTP client for Gemini's API. Writing an answer takes a model longer than a normal API call, hence the longer read timeout. */
    @Bean
    RestClient geminiRestClient(RestClient.Builder builder, AssistantProperties properties) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(20));
        return builder.baseUrl(properties.baseUrl()).requestFactory(requestFactory).build();
    }
}
