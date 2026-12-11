package com.onboardiq.service;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.onboardiq.config.OnboardingProperties;

/** Thin wrapper over the Gemini generateContent REST endpoint. Throws on any problem. */
@Component
public class GeminiClient {

    private final RestClient restClient;
    private final OnboardingProperties properties;

    public GeminiClient(@Qualifier("geminiRestClient") RestClient restClient, OnboardingProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    public String generate(String prompt) {
        Map<String, Object> request = Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))));

        JsonNode response = restClient.post()
                .uri("/v1beta/models/{model}:generateContent", properties.gemini().model())
                .header("x-goog-api-key", properties.gemini().apiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(JsonNode.class);

        JsonNode text = response == null ? null : response.at("/candidates/0/content/parts/0/text");
        if (text == null || text.isMissingNode() || text.asText().isBlank()) {
            throw new IllegalStateException("Gemini returned no text");
        }
        return text.asText().strip();
    }
}
