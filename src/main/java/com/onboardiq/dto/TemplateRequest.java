package com.onboardiq.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Body of POST /api/templates and PUT /api/templates/{id}. */
public record TemplateRequest(
        @NotNull(message = "Day number is required")
        @Min(value = 1, message = "Day number must be 1 or more")
        Integer dayNumber,

        @NotBlank(message = "Subject is required")
        @Size(max = 200, message = "Subject must be at most 200 characters")
        String subject,

        @NotBlank(message = "Body is required")
        String body,

        Boolean active) {
}
