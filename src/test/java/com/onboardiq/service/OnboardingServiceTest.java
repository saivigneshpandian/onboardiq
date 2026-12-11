package com.onboardiq.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.MailSendException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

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
 * Job tests against H2 (migrated by the real Flyway scripts, so the seeded Day 1 to Day 5
 * templates are present) with a mocked EmailSender: no real mail is ever sent.
 */
@SpringBootTest
@ActiveProfiles("test")
class OnboardingServiceTest {

    @Autowired OnboardingService onboardingService;
    @Autowired UserRepository userRepository;
    @Autowired EmailLogRepository logRepository;
    @Autowired EmailTemplateRepository templateRepository;
    @Autowired Clock clock;

    @MockitoBean EmailSender emailSender;

    private LocalDate today;

    @BeforeEach
    void cleanDatabase() {
        logRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
        today = LocalDate.now(clock);
    }

    private User user(String name, String email, int daysAgo) {
        return userRepository.save(new User(name, email, "Engineer", today.minusDays(daysAgo)));
    }

    private User user(String name, String email, int daysAgo, UserStatus status) {
        User u = user(name, email, daysAgo);
        u.setStatus(status);
        return userRepository.save(u);
    }

    private EmailLog logFor(User u, int day) {
        return logRepository.findByUser_IdAndDayNumber(u.getId(), day).orElseThrow();
    }

    private UserStatus statusOf(User u) {
        return userRepository.findById(u.getId()).orElseThrow().getStatus();
    }

    @Test
    void t01_userSignedUpTodayGetsDay1Template() {
        User asha = user("Asha", "asha@example.com", 0);

        JobSummary summary = onboardingService.runDaily();

        verify(emailSender, times(1)).send(eq("asha@example.com"), eq("Welcome aboard, Asha!"), contains("Day 1"));
        assertThat(summary.sent()).isEqualTo(1);
        assertThat(summary.due()).isEqualTo(1);
        EmailLog log = logFor(asha, 1);
        assertThat(log.getStatus()).isEqualTo(SendStatus.SENT);
        assertThat(log.getAttempts()).isEqualTo(1);
        assertThat(log.getErrorMessage()).isNull();
        assertThat(summary.runAt().getOffset().getTotalSeconds()).isEqualTo(5 * 3600 + 30 * 60);
    }

    @Test
    void t02_jobRunTwiceOnTheSameDaySendsOnce() {
        user("Asha", "asha@example.com", 0);

        JobSummary first = onboardingService.runDaily();
        JobSummary second = onboardingService.runDaily();

        assertThat(first.sent()).isEqualTo(1);
        assertThat(second.sent()).isZero();
        assertThat(second.due()).isZero();
        assertThat(second.skippedAlreadySent()).isEqualTo(1);
        verify(emailSender, times(1)).send(anyString(), anyString(), anyString());
        assertThat(logRepository.count()).isEqualTo(1);
    }

    @Test
    void t03_sendFailureIsLoggedAndTheJobContinues() {
        User broken = user("Broken", "broken@example.com", 0);
        User fine = user("Fine", "fine@example.com", 0);
        doThrow(new MailSendException("SMTP connection refused"))
                .when(emailSender).send(eq("broken@example.com"), anyString(), anyString());

        JobSummary summary = onboardingService.runDaily();

        assertThat(summary.failed()).isEqualTo(1);
        assertThat(summary.sent()).isEqualTo(1);
        EmailLog failedLog = logFor(broken, 1);
        assertThat(failedLog.getStatus()).isEqualTo(SendStatus.FAILED);
        assertThat(failedLog.getAttempts()).isEqualTo(1);
        assertThat(failedLog.getErrorMessage()).contains("SMTP connection refused");
        assertThat(logFor(fine, 1).getStatus()).isEqualTo(SendStatus.SENT);
    }

    @Test
    void t04_failedRowIsRetriedOnTheNextRunAndSucceeds() {
        User asha = user("Asha", "asha@example.com", 0);
        doThrow(new MailSendException("timeout")).when(emailSender).send(anyString(), anyString(), anyString());
        onboardingService.runDaily();
        Long firstRowId = logFor(asha, 1).getId();

        reset(emailSender); // Gmail is back
        JobSummary retry = onboardingService.runDaily();

        EmailLog log = logFor(asha, 1);
        assertThat(retry.sent()).isEqualTo(1);
        assertThat(log.getId()).isEqualTo(firstRowId);          // same row, not a new one
        assertThat(log.getStatus()).isEqualTo(SendStatus.SENT);
        assertThat(log.getAttempts()).isEqualTo(2);
        assertThat(log.getErrorMessage()).isNull();
        assertThat(logRepository.count()).isEqualTo(1);
    }

    @Test
    void t05_afterTheThirdFailureTheSendIsNotRetried() {
        User asha = user("Asha", "asha@example.com", 0);
        doThrow(new MailSendException("down")).when(emailSender).send(anyString(), anyString(), anyString());

        onboardingService.runDaily();
        onboardingService.runDaily();
        onboardingService.runDaily();
        JobSummary fourth = onboardingService.runDaily();

        verify(emailSender, times(3)).send(anyString(), anyString(), anyString());
        EmailLog log = logFor(asha, 1);
        assertThat(log.getStatus()).isEqualTo(SendStatus.FAILED);
        assertThat(log.getAttempts()).isEqualTo(3);
        assertThat(fourth.due()).isZero();
        assertThat(fourth.skippedAlreadySent()).isEqualTo(1);
    }

    @Test
    void t06_futureSignupDateIsSkipped() {
        User future = userRepository.save(new User("Future", "future@example.com", null, today.plusDays(2)));

        JobSummary summary = onboardingService.runDaily();

        verify(emailSender, never()).send(anyString(), anyString(), anyString());
        assertThat(summary.due()).isZero();
        assertThat(logRepository.count()).isZero();
        assertThat(statusOf(future)).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void t07_pausedUserIsSkipped() {
        user("Paused", "paused@example.com", 1, UserStatus.PAUSED);

        JobSummary summary = onboardingService.runDaily();

        verify(emailSender, never()).send(anyString(), anyString(), anyString());
        assertThat(summary.due()).isZero();
        assertThat(logRepository.count()).isZero();
    }

    @Test
    void t08_userBecomesCompletedAfterTheLastTemplateDay() {
        User asha = user("Asha", "asha@example.com", 4); // day 5 = last seeded template

        JobSummary summary = onboardingService.runDaily();

        verify(emailSender).send(eq("asha@example.com"), eq("You made it, Asha!"), anyString());
        assertThat(summary.sent()).isEqualTo(1);
        assertThat(statusOf(asha)).isEqualTo(UserStatus.COMPLETED);
    }

    @Test
    void midSequenceUserStaysActive() {
        User asha = user("Asha", "asha@example.com", 2); // day 3

        onboardingService.runDaily();

        verify(emailSender).send(eq("asha@example.com"), eq("3 tips to get more done, Asha"), anyString());
        assertThat(statusOf(asha)).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void userPastTheEndGetsNothingAndIsCompleted() {
        User late = user("Late", "late@example.com", 10); // day 11, sequence has 5 days

        JobSummary summary = onboardingService.runDaily();

        verify(emailSender, never()).send(anyString(), anyString(), anyString());
        assertThat(summary.due()).isZero();
        assertThat(statusOf(late)).isEqualTo(UserStatus.COMPLETED);
    }

    @Test
    void pausedUserResumesAtTheirRealDayWithoutBackfill() {
        User asha = user("Asha", "asha@example.com", 2, UserStatus.PAUSED);
        onboardingService.runDaily();

        asha.setStatus(UserStatus.ACTIVE);
        userRepository.save(asha);
        onboardingService.runDaily();

        verify(emailSender, times(1)).send(anyString(), anyString(), anyString());
        assertThat(logRepository.findByUser_IdOrderByDayNumberAsc(asha.getId()))
                .extracting(EmailLog::getDayNumber).containsExactly(3);
    }

    @Test
    void missingTemplateDayIsSkipped() {
        EmailTemplate day2 = templateRepository.findAllByOrderByDayNumberAsc().get(1);
        day2.setActive(false);
        templateRepository.save(day2);
        try {
            User asha = user("Asha", "asha@example.com", 1); // day 2, now without an active template

            JobSummary summary = onboardingService.runDaily();

            verify(emailSender, never()).send(anyString(), anyString(), anyString());
            assertThat(summary.due()).isZero();
            assertThat(statusOf(asha)).isEqualTo(UserStatus.ACTIVE);
        } finally {
            day2.setActive(true);
            templateRepository.save(day2);
        }
    }

    @Test
    void twoRunsAtTheSameMomentNeverSendTwice() throws Exception {
        for (int i = 0; i < 20; i++) {
            user("User " + i, "user" + i + "@example.com", i % 5);
        }
        doAnswer(inv -> { Thread.sleep(5); return null; })
                .when(emailSender).send(anyString(), anyString(), anyString());

        CountDownLatch start = new CountDownLatch(1);
        Callable<JobSummary> run = () -> { start.await(); return onboardingService.runDaily(); };
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<JobSummary>> futures = List.of(pool.submit(run), pool.submit(run));
            start.countDown();
            int totalSent = 0;
            for (Future<JobSummary> f : futures) {
                totalSent += f.get().sent();
            }

            assertThat(totalSent).isEqualTo(20);
            verify(emailSender, times(20)).send(anyString(), anyString(), anyString());
            assertThat(logRepository.count()).isEqualTo(20);
        } finally {
            pool.shutdownNow();
        }
    }
}
