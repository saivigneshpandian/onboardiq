package com.onboardiq.dto;

import java.time.OffsetDateTime;
import java.time.ZoneId;

import com.onboardiq.domain.EmailTemplate;

public record TemplateResponse(
        Long id,
        int dayNumber,
        String subject,
        String body,
        boolean active,
        OffsetDateTime updatedAt) {

    public static TemplateResponse from(EmailTemplate t, ZoneId zone) {
        return new TemplateResponse(t.getId(), t.getDayNumber(), t.getSubject(), t.getBody(), t.isActive(),
                t.getUpdatedAt() == null ? null : t.getUpdatedAt().atZone(zone).toOffsetDateTime());
    }
}
