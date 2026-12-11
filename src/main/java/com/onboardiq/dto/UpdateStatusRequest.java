package com.onboardiq.dto;

import com.onboardiq.domain.UserStatus;

import jakarta.validation.constraints.NotNull;

/** Body of PATCH /api/users/{id}/status. Only ACTIVE and PAUSED are accepted. */
public record UpdateStatusRequest(@NotNull(message = "Status is required") UserStatus status) {
}
