package com.onboardiq.dto;

import java.time.OffsetDateTime;
import java.time.ZoneId;

import com.onboardiq.domain.EmailLog;
import com.onboardiq.domain.SendStatus;

/** One send attempt. Build it inside a transaction: it reads the lazy user. */
public record LogResponse(
        Long id,
        Long userId,
        String userName,
        String userEmail,
        int dayNumber,
        Long templateId,
        SendStatus status,
        int attempts,
        String errorMessage,
        OffsetDateTime sentAt) {

    public static LogResponse from(EmailLog log, ZoneId zone) {
        return new LogResponse(
                log.getId(),
                log.getUser().getId(),
                log.getUser().getName(),
                log.getUser().getEmail(),
                log.getDayNumber(),
                log.getTemplate().getId(),
                log.getStatus(),
                log.getAttempts(),
                log.getErrorMessage(),
                log.getSentAt() == null ? null : log.getSentAt().atZone(zone).toOffsetDateTime());
    }
}
