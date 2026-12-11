package com.onboardiq.service;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.onboardiq.config.OnboardingProperties;
import com.onboardiq.domain.User;

/**
 * Optionally rewrites an email body for one user with Gemini. Never fails: when Gemini is
 * off, errors, returns nothing or takes longer than the timeout (5 s), the plain body is used.
 */
@Component
public class GeminiPersonalizer {

    private static final Logger log = LoggerFactory.getLogger(GeminiPersonalizer.class);

    private final GeminiClient client;
    private final OnboardingProperties properties;

    public GeminiPersonalizer(GeminiClient client, OnboardingProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    public String personalize(User user, int day, String plainBody) {
        OnboardingProperties.Gemini gemini = properties.gemini();
        if (!gemini.usable()) {
            return plainBody;
        }
        CompletableFuture<String> call = CompletableFuture.supplyAsync(() -> client.generate(prompt(user, day, plainBody)));
        try {
            String result = call.get(gemini.timeout().toMillis(), TimeUnit.MILLISECONDS);
            return result == null || result.isBlank() ? plainBody : result;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            call.cancel(true);
            return plainBody;
        } catch (Exception e) {
            call.cancel(true);
            log.warn("Gemini personalisation failed for user {} day {}, sending plain template: {}",
                    user.getId(), day, e.toString());
            return plainBody;
        }
    }

    static String prompt(User user, int day, String body) {
        String role = user.getRole() == null || user.getRole().isBlank() ? "a new user" : user.getRole();
        return """
                You personalise onboarding emails. Rewrite the email body below for %s, who works as %s. \
                It is day %d of their onboarding. Keep every fact, step and link, keep roughly the same length, \
                plain text only, no subject line, no placeholders. Reply with the body only.

                %s""".formatted(user.getName(), role, day, body);
    }
}
