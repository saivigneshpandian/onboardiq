package com.onboardiq.dto;

import java.util.Map;

import com.onboardiq.domain.UserStatus;

/** GET /api/stats: users by status, plus sends and failures since midnight (IST). */
public record StatsResponse(Map<UserStatus, Long> usersByStatus, long sentToday, long failedToday) {
}
