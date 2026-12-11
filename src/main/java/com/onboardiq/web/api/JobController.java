package com.onboardiq.web.api;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.onboardiq.dto.JobSummary;
import com.onboardiq.service.OnboardingService;

@RestController
public class JobController {

    private final OnboardingService onboardingService;

    public JobController(OnboardingService onboardingService) {
        this.onboardingService = onboardingService;
    }

    /** Runs the daily job now (demos and testing). Safe to call repeatedly: nothing is sent twice. */
    @PostMapping("/api/jobs/run")
    public JobSummary run() {
        return onboardingService.runDaily();
    }
}
