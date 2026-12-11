package com.onboardiq.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;

import com.onboardiq.domain.User;
import com.onboardiq.domain.UserStatus;

/** A user as the API returns it, with the computed onboarding day. */
public record UserResponse(
        Long id,
        String name,
        String email,
        String role,
        LocalDate signupDate,
        UserStatus status,
        long currentDay,
        OffsetDateTime createdAt) {

    public static UserResponse from(User user, long currentDay, ZoneId zone) {
        return new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                user.getSignupDate(),
                user.getStatus(),
                currentDay,
                user.getCreatedAt() == null ? null : user.getCreatedAt().atZone(zone).toOffsetDateTime());
    }
}
