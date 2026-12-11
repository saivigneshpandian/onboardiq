package com.onboardiq.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class GeminiConfig {

    public static final String GEMINI_BASE_URL = "https://generativelanguage.googleapis.com";

    /** HTTP client for the Gemini API, with connect and read timeouts from config. */
    @Bean
    public RestClient geminiRestClient(OnboardingProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.gemini().timeout());
        factory.setReadTimeout(properties.gemini().timeout());
        return RestClient.builder()
                .baseUrl(GEMINI_BASE_URL)
                .requestFactory(factory)
                .build();
    }
}
