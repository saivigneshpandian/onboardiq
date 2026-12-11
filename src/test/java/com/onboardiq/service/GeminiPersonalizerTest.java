package com.onboardiq.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.LocalDate;
import java.util.concurrent.CountDownLatch;

import org.junit.jupiter.api.Test;

import com.onboardiq.config.OnboardingProperties;
import com.onboardiq.domain.User;

class GeminiPersonalizerTest {

    private static final String PLAIN = "Hi Asha, welcome to day 1.";
    private final User asha = new User("Asha Rao", "asha@example.com", "Product Manager", LocalDate.of(2026, 12, 10));
    private final GeminiClient client = mock(GeminiClient.class);

    private static OnboardingProperties props(boolean enabled, String key, Duration timeout) {
        return new OnboardingProperties("0 0 9 * * *", "Asia/Kolkata", 3, true,
                new OnboardingProperties.Gemini(enabled, key, "gemini-2.5-flash", timeout));
    }

    @Test
    void t10_apiErrorFallsBackToPlainTemplate() {
        when(client.generate(anyString())).thenThrow(new RuntimeException("503 Service Unavailable"));
        GeminiPersonalizer personalizer = new GeminiPersonalizer(client, props(true, "key", Duration.ofSeconds(5)));

        assertThat(personalizer.personalize(asha, 1, PLAIN)).isEqualTo(PLAIN);
    }

    @Test
    void t10_timeoutFallsBackToPlainTemplate() {
        CountDownLatch geminiHangs = new CountDownLatch(1);
        when(client.generate(anyString())).thenAnswer(inv -> {
            geminiHangs.await(); // never answers until the test is over
            return "too late";
        });
        GeminiPersonalizer personalizer = new GeminiPersonalizer(client, props(true, "key", Duration.ofMillis(200)));

        try {
            assertThat(personalizer.personalize(asha, 1, PLAIN)).isEqualTo(PLAIN);
        } finally {
            geminiHangs.countDown();
        }
    }

    @Test
    void usesGeminiTextWhenTheCallSucceeds() {
        when(client.generate(anyString())).thenReturn("Hi Asha, as a PM you will love day 1.");
        GeminiPersonalizer personalizer = new GeminiPersonalizer(client, props(true, "key", Duration.ofSeconds(5)));

        assertThat(personalizer.personalize(asha, 1, PLAIN)).isEqualTo("Hi Asha, as a PM you will love day 1.");
    }

    @Test
    void blankAnswerFallsBackToPlainTemplate() {
        when(client.generate(anyString())).thenReturn("   ");
        GeminiPersonalizer personalizer = new GeminiPersonalizer(client, props(true, "key", Duration.ofSeconds(5)));

        assertThat(personalizer.personalize(asha, 1, PLAIN)).isEqualTo(PLAIN);
    }

    @Test
    void disabledOrMissingKeyNeverCallsGemini() {
        assertThat(new GeminiPersonalizer(client, props(false, "key", Duration.ofSeconds(5)))
                .personalize(asha, 1, PLAIN)).isEqualTo(PLAIN);
        assertThat(new GeminiPersonalizer(client, props(true, "", Duration.ofSeconds(5)))
                .personalize(asha, 1, PLAIN)).isEqualTo(PLAIN);
        verifyNoInteractions(client);
    }

    @Test
    void promptCarriesNameRoleDayAndBody() {
        String prompt = GeminiPersonalizer.prompt(asha, 2, PLAIN);
        assertThat(prompt).contains("Asha Rao", "Product Manager", "day 2", PLAIN);
    }
}
