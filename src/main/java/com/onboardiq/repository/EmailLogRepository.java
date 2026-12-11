package com.onboardiq.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.onboardiq.domain.EmailLog;
import com.onboardiq.domain.SendStatus;

public interface EmailLogRepository extends JpaRepository<EmailLog, Long> {

    /**
     * Users due an email today: ACTIVE, with an active template for their current day, and
     * either no log row for that day yet or a FAILED row with attempts left.
     *
     * <p>Current day = (today - signup_date) + 1. TIMESTAMPDIFF(DAY, signup, today) is the same
     * number as MySQL's DATEDIFF(today, signup), and it also runs on H2 for the tests.
     * {@code today} is passed in from Java so it is "today" in Asia/Kolkata, not in the
     * database server's zone. A future signup date gives a day below 1, which no template matches.
     *
     * <p>Each row: [user_id, template_id, day_number, log_id (null if never tried)].
     */
    @Query(value = """
            SELECT u.id AS user_id, t.id AS template_id, t.day_number AS day_number, l.id AS log_id
            FROM users u
            JOIN email_template t
              ON t.day_number = TIMESTAMPDIFF(DAY, u.signup_date, :today) + 1
             AND t.active = TRUE
            LEFT JOIN email_log l
              ON l.user_id = u.id AND l.day_number = t.day_number
            WHERE u.status = 'ACTIVE'
              AND (l.id IS NULL OR (l.status = 'FAILED' AND l.attempts < :maxAttempts))
            ORDER BY u.id
            """, nativeQuery = true)
    List<Object[]> findDueToday(@Param("today") LocalDate today, @Param("maxAttempts") int maxAttempts);

    /** ACTIVE users whose email for today already exists and must not be (re)sent. */
    @Query(value = """
            SELECT COUNT(*)
            FROM users u
            JOIN email_template t
              ON t.day_number = TIMESTAMPDIFF(DAY, u.signup_date, :today) + 1
             AND t.active = TRUE
            JOIN email_log l
              ON l.user_id = u.id AND l.day_number = t.day_number
            WHERE u.status = 'ACTIVE'
              AND NOT (l.status = 'FAILED' AND l.attempts < :maxAttempts)
            """, nativeQuery = true)
    long countAlreadyHandledToday(@Param("today") LocalDate today, @Param("maxAttempts") int maxAttempts);

    /**
     * Step 1 of claim-then-send: insert a PENDING row. If another run (or another app
     * instance) already has a row for this user and day, the UNIQUE (user_id, day_number)
     * key rejects this insert with a DataIntegrityViolationException, and we do not send.
     */
    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO email_log (user_id, template_id, day_number, status, attempts, sent_at)
            VALUES (:userId, :templateId, :dayNumber, 'PENDING', 1, :now)
            """, nativeQuery = true)
    int insertClaim(@Param("userId") Long userId, @Param("templateId") Long templateId,
                    @Param("dayNumber") int dayNumber, @Param("now") Instant now);

    /**
     * Claims a FAILED row for a retry by updating that same row (never inserting a new one).
     * The WHERE clause makes it atomic: if two runs race, only one update matches and gets 1 back.
     */
    @Modifying
    @Transactional
    @Query("""
            update EmailLog l
               set l.status = com.onboardiq.domain.SendStatus.PENDING,
                   l.attempts = l.attempts + 1,
                   l.sentAt = :now
             where l.id = :id
               and l.status = com.onboardiq.domain.SendStatus.FAILED
               and l.attempts < :maxAttempts
            """)
    int claimRetry(@Param("id") Long id, @Param("maxAttempts") int maxAttempts, @Param("now") Instant now);

    @Modifying
    @Transactional
    @Query("""
            update EmailLog l
               set l.status = com.onboardiq.domain.SendStatus.SENT, l.errorMessage = null, l.sentAt = :now
             where l.id = :id
            """)
    int markSent(@Param("id") Long id, @Param("now") Instant now);

    @Modifying
    @Transactional
    @Query("""
            update EmailLog l
               set l.status = com.onboardiq.domain.SendStatus.FAILED, l.errorMessage = :error, l.sentAt = :now
             where l.id = :id
            """)
    int markFailed(@Param("id") Long id, @Param("error") String error, @Param("now") Instant now);

    Optional<EmailLog> findByUser_IdAndDayNumber(Long userId, int dayNumber);

    @Query("select l from EmailLog l join fetch l.user order by l.sentAt desc, l.id desc")
    List<EmailLog> findAllNewestFirst();

    @Query("select l from EmailLog l join fetch l.user where l.status = :status order by l.sentAt desc, l.id desc")
    List<EmailLog> findByStatusNewestFirst(@Param("status") SendStatus status);

    List<EmailLog> findByUser_IdOrderByDayNumberAsc(Long userId);

    long countByStatusAndSentAtGreaterThanEqual(SendStatus status, Instant since);

    @Modifying
    @Transactional
    @Query("delete from EmailLog l where l.user.id = :userId")
    int deleteByUserId(@Param("userId") Long userId);
}
