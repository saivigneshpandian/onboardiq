package com.onboardiq.dto;

import java.time.OffsetDateTime;

/** The one error shape every endpoint returns. */
public record ErrorResponse(OffsetDateTime timestamp, int status, String error, String message, String path) {
}
