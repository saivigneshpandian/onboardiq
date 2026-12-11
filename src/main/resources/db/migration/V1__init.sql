-- OnboardIQ schema. Written to run on MySQL 8 and on H2 (MySQL mode) for tests.

CREATE TABLE users (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    name        VARCHAR(100) NOT NULL,
    email       VARCHAR(150) NOT NULL,
    role        VARCHAR(50),
    signup_date DATE         NOT NULL,
    status      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'PAUSED', 'COMPLETED'))
);

CREATE INDEX ix_users_status_signup ON users (status, signup_date);

CREATE TABLE email_template (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    day_number INT          NOT NULL,
    subject    VARCHAR(200) NOT NULL,
    body       TEXT         NOT NULL,
    active     BOOLEAN      NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_template_day UNIQUE (day_number),
    CONSTRAINT ck_template_day CHECK (day_number >= 1)
);

CREATE TABLE email_log (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    user_id       BIGINT       NOT NULL,
    template_id   BIGINT       NOT NULL,
    day_number    INT          NOT NULL,
    status        VARCHAR(20)  NOT NULL,
    attempts      INT          NOT NULL DEFAULT 1,
    error_message VARCHAR(500),
    sent_at       TIMESTAMP    NULL,
    PRIMARY KEY (id),
    -- The duplicate guard: at most one row per user per onboarding day.
    CONSTRAINT uk_log_user_day UNIQUE (user_id, day_number),
    CONSTRAINT ck_log_status CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    CONSTRAINT fk_log_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_log_template FOREIGN KEY (template_id) REFERENCES email_template (id)
);

CREATE INDEX ix_log_status_sent ON email_log (status, sent_at);
