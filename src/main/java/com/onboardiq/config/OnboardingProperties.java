package com.onboardiq.config;

import java.time.Duration;
import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Everything under {@code onboarding.*} in application.yml.
 *
 * @param cron        when the daily job runs (Spring 6-field cron)
 * @param zone        time zone for the cron and for computing each user's onboarding day
 * @param maxAttempts how many times one user's email for one day may be tried
 * @param dryRun      true = log emails instead of sending them
 * @param gemini      optional AI personalisation settings
 */
@ConfigurationProperties(prefix = "onboarding")
public record OnboardingProperties(
        @DefaultValue("0 0 9 * * *") String cron,
        @DefaultValue("Asia/Kolkata") String zone,
        @DefaultValue("3") int maxAttempts,
        @DefaultValue("false") boolean dryRun,
        @DefaultValue Gemini gemini) {

    public record Gemini(
            @DefaultValue("false") boolean enabled,
            @DefaultValue("") String apiKey,
            @DefaultValue("gemini-2.5-flash") String model,
            @DefaultValue("5s") Duration timeout) {

        /** Gemini is used only when switched on and a key is present. */
        public boolean usable() {
            return enabled && apiKey != null && !apiKey.isBlank();
        }
    }

    public ZoneId zoneId() {
        return ZoneId.of(zone);
    }
}
