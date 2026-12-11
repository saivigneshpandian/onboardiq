package com.onboardiq.config;

import java.time.Clock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(OnboardingProperties.class)
public class AppConfig {

    /**
     * One clock in the configured zone (Asia/Kolkata by default). Every "today" in the
     * app comes from here, so the server's own time zone never matters, and tests can
     * swap in a fixed clock.
     */
    @Bean
    public Clock clock(OnboardingProperties properties) {
        return Clock.system(properties.zoneId());
    }
}
