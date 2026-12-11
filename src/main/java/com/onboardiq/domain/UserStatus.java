package com.onboardiq.domain;

public enum UserStatus {
    /** Receives the email for their current day. */
    ACTIVE,
    /** Paused by the admin; skipped until reactivated. Missed days are not back-filled. */
    PAUSED,
    /** The sequence has ended; no more emails. */
    COMPLETED
}
