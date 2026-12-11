package com.onboardiq.domain;

public enum SendStatus {
    /** Claimed by a job run; the email is being sent right now (or the run crashed mid-send). */
    PENDING,
    SENT,
    FAILED
}
