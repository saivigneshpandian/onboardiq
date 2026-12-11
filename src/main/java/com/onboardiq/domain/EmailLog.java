package com.onboardiq.domain;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * One row per (user, onboarding day). The unique key on (user_id, day_number) is what
 * makes a duplicate send impossible: see OnboardingService for how it is used.
 */
@Entity
@Table(name = "email_log",
        uniqueConstraints = @UniqueConstraint(name = "uk_log_user_day", columnNames = {"user_id", "day_number"}))
public class EmailLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "template_id", nullable = false)
    private EmailTemplate template;

    @Column(name = "day_number", nullable = false)
    private int dayNumber;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private SendStatus status;

    @Column(nullable = false)
    private int attempts = 1;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "sent_at")
    private Instant sentAt;

    protected EmailLog() {
        // for JPA
    }

    public EmailLog(User user, EmailTemplate template, int dayNumber, SendStatus status, int attempts,
                    String errorMessage, Instant sentAt) {
        this.user = user;
        this.template = template;
        this.dayNumber = dayNumber;
        this.status = status;
        this.attempts = attempts;
        this.errorMessage = errorMessage;
        this.sentAt = sentAt;
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public EmailTemplate getTemplate() { return template; }
    public int getDayNumber() { return dayNumber; }
    public SendStatus getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public String getErrorMessage() { return errorMessage; }
    public Instant getSentAt() { return sentAt; }
}
