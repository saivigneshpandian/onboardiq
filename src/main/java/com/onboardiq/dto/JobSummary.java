package com.onboardiq.dto;

import java.time.OffsetDateTime;

/**
 * What one run of the daily job did.
 *
 * @param due                emails attempted this run (sent + failed)
 * @param sent               emails sent
 * @param failed             emails that failed (retried next run while attempts remain)
 * @param skippedAlreadySent users whose email for today already exists, so nothing was sent
 */
public record JobSummary(OffsetDateTime runAt, int due, int sent, int failed, int skippedAlreadySent) {
}
