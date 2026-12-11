package com.onboardiq.dto;

import java.util.List;

/** GET /api/users/{id}: the user plus every send attempt for them. */
public record UserDetailResponse(UserResponse user, List<LogResponse> history) {
}
