package com.onboardiq.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.onboardiq.config.OnboardingProperties;
import com.onboardiq.domain.EmailLog;
import com.onboardiq.domain.EmailTemplate;
import com.onboardiq.domain.SendStatus;
import com.onboardiq.domain.User;
import com.onboardiq.domain.UserStatus;
import com.onboardiq.dto.JobSummary;
import com.onboardiq.repository.EmailLogRepository;
import com.onboardiq.repository.EmailTemplateRepository;
import com.onboardiq.repository.UserRepository;

/**
 * The daily onboarding run: for every user due today, claim, render, send, record.
 *
 * <h2>Why no email is ever sent twice</h2>
 * <ol>
 *   <li>email_log has UNIQUE (user_id, day_number), so the database holds at most one row per
 *       user per day, whatever the application does.</li>
 *   <li>Before sending, the job <b>claims</b> the send by inserting a PENDING row, and that insert
 *       commits on its own. A second run, or a second app instance running at the same moment,
 *       tries the same insert, the unique key rejects it, and that run skips the user. Only the
 *       run whose insert succeeded goes on to send.</li>
 *   <li>A FAILED send is retried by updating the same row with
 *       {@code WHERE status = 'FAILED' AND attempts < max}. If two runs race on a retry, only one
 *       update matches a row, so only one of them sends. After the third failure the row no
 *       longer matches and is left alone.</li>
 *   <li>If the app crashes after claiming but before recording the result, the row stays PENDING
 *       and is never picked up again: the design prefers a missed email to a duplicate one.</li>
 * </ol>
 */
@Service
public class OnboardingService {

    private static final Logger log = LoggerFactory.getLogger(OnboardingService.class);
    private static final int MAX_ERROR_LENGTH = 500;

    private enum Outcome { SENT, FAILED, SKIPPED }

    private final UserRepository userRepository;
    private final EmailTemplateRepository templateRepository;
    private final EmailLogRepository logRepository;
    private final TemplateRenderer renderer;
    private final GeminiPersonalizer personalizer;
    private final EmailSender emailSender;
    private final OnboardingProperties properties;
    private final TransactionTemplate tx;
    private final Clock clock;

    public OnboardingService(UserRepository userRepository, EmailTemplateRepository templateRepository,
                             EmailLogRepository logRepository, TemplateRenderer renderer,
                             GeminiPersonalizer personalizer, EmailSender emailSender,
                             OnboardingProperties properties, TransactionTemplate tx, Clock clock) {
        this.userRepository = userRepository;
        this.templateRepository = templateRepository;
        this.logRepository = logRepository;
        this.renderer = renderer;
        this.personalizer = personalizer;
        this.emailSender = emailSender;
        this.properties = properties;
        this.tx = tx;
        this.clock = clock;
    }

    public JobSummary runDaily() {
        OffsetDateTime runAt = OffsetDateTime.now(clock);
        LocalDate today = runAt.toLocalDate();
        int maxAttempts = properties.maxAttempts();
        log.info("Onboarding job started for {} ({})", today, clock.getZone());

        List<Integer> activeDays = templateRepository.findActiveDayNumbers();
        int lastDay = activeDays.isEmpty() ? 0 : activeDays.get(activeDays.size() - 1);
        warnAboutGaps(activeDays, lastDay, today);

        int skipped = (int) logRepository.countAlreadyHandledToday(today, maxAttempts);
        List<Object[]> dueRows = logRepository.findDueToday(today, maxAttempts);

        int sent = 0;
        int failed = 0;
        for (Object[] row : dueRows) {
            DueSend due = DueSend.of(row);
            Outcome outcome;
            try {
                outcome = process(due, lastDay, maxAttempts);
            } catch (RuntimeException e) {
                // One bad user must never stop the job for everyone else.
                log.error("Unexpected error for user {} day {}", due.userId(), due.dayNumber(), e);
                outcome = Outcome.FAILED;
            }
            switch (outcome) {
                case SENT -> sent++;
                case FAILED -> failed++;
                case SKIPPED -> skipped++;
            }
        }

        // Users whose sequence is already over (signed up more than lastDay days ago) are finished:
        // nothing is back-filled for them, they simply become COMPLETED.
        if (lastDay > 0) {
            int finished = userRepository.completeUsersSignedUpBefore(today.minusDays(lastDay - 1L));
            if (finished > 0) {
                log.info("Marked {} user(s) COMPLETED: past the last template day", finished);
            }
        }

        JobSummary summary = new JobSummary(runAt, sent + failed, sent, failed, skipped);
        log.info("Onboarding job finished: due={} sent={} failed={} skippedAlreadySent={}",
                summary.due(), summary.sent(), summary.failed(), summary.skippedAlreadySent());
        return summary;
    }

    private Outcome process(DueSend due, int lastDay, int maxAttempts) {
        // 1. Claim (commits on its own, before anything is sent).
        Optional<Long> claimedLogId = claim(due, maxAttempts);
        if (claimedLogId.isEmpty()) {
            return Outcome.SKIPPED;
        }
        long logId = claimedLogId.get();

        User user = userRepository.findById(due.userId()).orElseThrow();
        EmailTemplate template = templateRepository.findById(due.templateId()).orElseThrow();

        // 2. Render, 3. Send.
        try {
            String subject = renderer.render(template.getSubject(), user, due.dayNumber());
            String plainBody = renderer.render(template.getBody(), user, due.dayNumber());
            String body = personalizer.personalize(user, due.dayNumber(), plainBody);
            emailSender.send(user.getEmail(), subject, body);
        } catch (Exception e) {
            // 4a. Record failure on the same row; the next run retries it while attempts remain.
            logRepository.markFailed(logId, errorText(e), Instant.now(clock));
            log.warn("Send failed for user {} day {}: {}", user.getId(), due.dayNumber(), errorText(e));
            return Outcome.FAILED;
        }

        // 4b. Record success, and finish the user if this was the last day, in one transaction.
        tx.executeWithoutResult(status -> {
            logRepository.markSent(logId, Instant.now(clock));
            if (due.dayNumber() >= lastDay) {
                userRepository.updateStatus(user.getId(), UserStatus.COMPLETED);
            }
        });
        return Outcome.SENT;
    }

    /** Returns the email_log id this run now owns, or empty if another run owns it or it is done. */
    private Optional<Long> claim(DueSend due, int maxAttempts) {
        Instant now = Instant.now(clock);
        if (due.logId() != null) {
            return logRepository.claimRetry(due.logId(), maxAttempts, now) == 1
                    ? Optional.of(due.logId())
                    : Optional.empty();
        }
        try {
            logRepository.insertClaim(due.userId(), due.templateId(), due.dayNumber(), now);
        } catch (DataIntegrityViolationException duplicate) {
            // The unique key said someone else got here first. Look at their row.
            EmailLog existing = logRepository.findByUser_IdAndDayNumber(due.userId(), due.dayNumber()).orElse(null);
            if (existing != null && existing.getStatus() == SendStatus.FAILED
                    && logRepository.claimRetry(existing.getId(), maxAttempts, now) == 1) {
                return Optional.of(existing.getId());
            }
            log.info("User {} day {} already claimed by another run; skipping", due.userId(), due.dayNumber());
            return Optional.empty();
        }
        return logRepository.findByUser_IdAndDayNumber(due.userId(), due.dayNumber()).map(EmailLog::getId);
    }

    /** Logs a WARN for each missing template day that an active user is on today. */
    private void warnAboutGaps(List<Integer> activeDays, int lastDay, LocalDate today) {
        if (activeDays.isEmpty()) {
            log.warn("No active email templates: nothing will be sent");
            return;
        }
        Set<Integer> present = new HashSet<>(activeDays);
        for (int day = 1; day < lastDay; day++) {
            if (!present.contains(day)) {
                long affected = userRepository.countByStatusAndSignupDate(UserStatus.ACTIVE, today.minusDays(day - 1L));
                if (affected > 0) {
                    log.warn("No active template for day {}: skipping that day for {} user(s)", day, affected);
                }
            }
        }
    }

    private static String errorText(Exception e) {
        String text = e.getMessage() == null ? e.getClass().getSimpleName() : e.getClass().getSimpleName() + ": " + e.getMessage();
        return text.length() > MAX_ERROR_LENGTH ? text.substring(0, MAX_ERROR_LENGTH) : text;
    }

    /** One row of the due-users query. */
    record DueSend(Long userId, Long templateId, int dayNumber, Long logId) {
        static DueSend of(Object[] row) {
            return new DueSend(
                    ((Number) row[0]).longValue(),
                    ((Number) row[1]).longValue(),
                    ((Number) row[2]).intValue(),
                    row[3] == null ? null : ((Number) row[3]).longValue());
        }
    }
}
