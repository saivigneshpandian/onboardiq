package com.onboardiq.scheduler;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.onboardiq.service.OnboardingService;

/** Runs the onboarding send once a day, 09:00 Asia/Kolkata by default (onboarding.cron / onboarding.zone). */
@Component
public class OnboardingJob {

    private final OnboardingService onboardingService;

    public OnboardingJob(OnboardingService onboardingService) {
        this.onboardingService = onboardingService;
    }

    /** The summary is logged at INFO by OnboardingService. */
    @Scheduled(cron = "${onboarding.cron}", zone = "${onboarding.zone}")
    public void run() {
        onboardingService.runDaily();
    }
}
