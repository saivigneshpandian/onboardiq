# OnboardIQ: Technical Specification

Dec 11, 2026 · Sai

## Overview

OnboardIQ is a Java Spring Boot service that sends each new user a day-by-day onboarding email sequence automatically, tracks which day every user is on, and guarantees no email is ever sent twice. It is a code-first rebuild of an onboarding automation originally built in n8n, and is meant to show core Java, SQL, REST and testing skills for GenC-style interviews.

**Problem.** New users of a product need a short series of guidance emails (Day 1 intro, Day 2 setup, Day 3 tips). Sending them by hand does not scale, and a naive script either forgets users or sends duplicates when it re-runs.

**Goals**

- Send the right template to each active user once per onboarding day, on schedule, with zero duplicates.
- Let an admin add users and edit templates from a simple web dashboard.
- Record every send attempt (success or failure) so the history can be audited.
- Optionally personalise each email body with Google Gemini, falling back to the plain template if the API fails.
- Ship with automated tests that prove the no-duplicate rule.

**Non-goals (v1)**

- No end-user login or self-signup page; users are added by the admin.
- No open or click tracking, unsubscribe links or marketing analytics.
- No multi-tenant support; one product, one admin.
- No message queue; sending runs inside the scheduled job.

## Users and user stories

Two actors: the **Admin**, who manages users and templates in the dashboard, and the **End user**, who only receives emails.

| ID | As a… | I want to… | So that… |
|---|---|---|---|
| US-01 | Admin | add a user with name, email and signup date | they enter the onboarding sequence |
| US-02 | Admin | see every user's current onboarding day and status | I know who is progressing |
| US-03 | Admin | create and edit the email template for each day | I can change content without touching code |
| US-04 | Admin | pause or reactivate a user | a user who asks can be stopped |
| US-05 | Admin | see the send log, including failures | I can audit and debug delivery |
| US-06 | Admin | trigger the daily job manually | I can demo and test without waiting a day |
| US-07 | End user | receive exactly one email per onboarding day | I am guided without spam |
| US-08 | End user | stop receiving emails after the sequence ends | the onboarding has a clear finish |

## Functional requirements

| ID | Requirement | Priority |
|---|---|---|
| FR-01 | Create, list, update and deactivate users (name, email, role, signup date, status) | Must |
| FR-02 | Reject duplicate emails and invalid email formats with a clear 400 error | Must |
| FR-03 | Create, list and update email templates, one per day number (Day 1 to Day N) | Must |
| FR-04 | Compute each user's onboarding day as (today − signup date) + 1, in the configured time zone (Asia/Kolkata) | Must |
| FR-05 | Run a scheduled job once a day (default 09:00 IST, configurable by cron) that sends the due template to every ACTIVE user | Must |
| FR-06 | Never send the same day's email to the same user twice, even if the job runs twice or two instances run at once | Must |
| FR-07 | Log every attempt (user, day, template, status SENT/FAILED, error message, timestamp) | Must |
| FR-08 | Retry FAILED sends on the next run, up to 3 attempts per user per day | Should |
| FR-09 | Mark a user COMPLETED after the last template day has been sent | Should |
| FR-10 | Provide an endpoint to trigger the job manually for demos | Should |
| FR-11 | Replace placeholders such as {{name}} and {{day}} in subject and body | Must |
| FR-12 | Optionally personalise the body with Gemini; on any API error, send the plain template | Could |
| FR-13 | Dashboard pages for users, templates and the send log | Must |

**Non-functional requirements**

- The daily job processes 1,000 users in under 2 minutes on a laptop.
- No secrets (Gmail app password, Gemini key) are committed to Git.
- All endpoints return JSON errors with a consistent shape: `timestamp`, `status`, `error`, `message`, `path`.
- Service-layer code has at least 70% line coverage from unit tests.

## Architecture and tech stack

One Spring Boot application with two entry points: the admin's web requests and the daily scheduled job. Both go through the service layer to MySQL; only the job sends email. The OnboardingService holds the core logic: it writes a claim row to MySQL before calling Gmail, so the unique key blocks any second send.

| Layer | Technology | Version |
|---|---|---|
| Language | Java | 17 |
| Framework | Spring Boot (Web, Data JPA, Validation, Mail, Thymeleaf) | 3.x |
| Build | Maven | 3.9+ |
| Database | MySQL (H2 for tests) | 8.x |
| Migrations | Flyway | 10.x |
| Scheduling | Spring @Scheduled | built in |
| Email | JavaMailSender over Gmail SMTP | built in |
| Front end | Thymeleaf, HTML, CSS, vanilla JS | — |
| Tests | JUnit 5, Mockito, MockMvc | bundled |
| AI (optional) | Google Gemini API | — |
| Dev tools | IntelliJ IDEA, Postman, Docker Compose, Git/GitHub | — |

## Data model

Three tables in MySQL 8. The unique key on `email_log (user_id, day_number)` makes duplicate sends impossible at the database level.

**users**

| Column | Type | Rules |
|---|---|---|
| id | BIGINT | PK, auto-increment |
| name | VARCHAR(100) | not null |
| email | VARCHAR(150) | not null, unique |
| role | VARCHAR(50) | optional, used for personalisation |
| signup_date | DATE | not null |
| status | VARCHAR(20) | ACTIVE, PAUSED or COMPLETED; default ACTIVE |
| created_at | TIMESTAMP | default now |

**email_template**

| Column | Type | Rules |
|---|---|---|
| id | BIGINT | PK, auto-increment |
| day_number | INT | not null, unique, ≥ 1 |
| subject | VARCHAR(200) | not null, may contain {{name}} |
| body | TEXT | not null, may contain {{name}}, {{day}} |
| active | BOOLEAN | default true |
| updated_at | TIMESTAMP | updated on change |

**email_log**

| Column | Type | Rules |
|---|---|---|
| id | BIGINT | PK, auto-increment |
| user_id | BIGINT | FK → users.id, not null |
| template_id | BIGINT | FK → email_template.id, not null |
| day_number | INT | not null |
| status | VARCHAR(20) | PENDING, SENT or FAILED |
| attempts | INT | default 1 |
| error_message | VARCHAR(500) | null when SENT |
| sent_at | TIMESTAMP | time of last attempt |
| | | UNIQUE (user_id, day_number) |

**Key query: users due today**

```sql
SELECT u.*
FROM users u
JOIN email_template t
  ON t.day_number = DATEDIFF(CURRENT_DATE, u.signup_date) + 1
 AND t.active = TRUE
LEFT JOIN email_log l
  ON l.user_id = u.id AND l.day_number = t.day_number
WHERE u.status = 'ACTIVE'
  AND (l.id IS NULL OR (l.status = 'FAILED' AND l.attempts < 3));
```

## REST API

Base path `/api`. All bodies are JSON. Validation errors return 400, missing records 404, duplicates 409.

| Method | Path | Purpose | Success |
|---|---|---|---|
| POST | /api/users | Create a user | 201 + user |
| GET | /api/users?status=ACTIVE | List users, optional status filter, includes computed currentDay | 200 |
| GET | /api/users/{id} | One user with their send history | 200 |
| PATCH | /api/users/{id}/status | Set ACTIVE or PAUSED | 200 |
| DELETE | /api/users/{id} | Delete a user and their logs | 204 |
| POST | /api/templates | Create a template for a day | 201 |
| GET | /api/templates | List templates ordered by day | 200 |
| PUT | /api/templates/{id} | Update subject, body, active | 200 |
| GET | /api/logs?status=FAILED | Send log, newest first, optional status filter | 200 |
| POST | /api/jobs/run | Run the daily job now; returns a summary | 200 |
| GET | /api/stats | Counts: users by status, sends today, failures today | 200 |

Example: create a user

```
POST /api/users
{ "name": "Asha Rao", "email": "asha@example.com", "role": "Product Manager", "signupDate": "2026-12-10" }
```

Example: job summary

```
{ "runAt": "2026-12-12T09:00:00+05:30", "due": 42, "sent": 41, "failed": 1, "skippedAlreadySent": 3 }
```

Error shape

```
{ "timestamp": "2026-12-12T09:00:01+05:30", "status": 409, "error": "Conflict", "message": "Email already exists", "path": "/api/users" }
```

## Scheduler and email sending logic

The daily job is a Spring `@Scheduled` method that loads users due today, claims each send in the database first, then sends, so a crash or a second run can never send twice.

**Job steps (OnboardingJob.run)**

1. Read `onboarding.cron` (default `0 0 9 * * *`, zone Asia/Kolkata) and start the run.
2. Load due users with the key query from the Data model section.
3. For each user, in its own transaction:
   a. **Claim:** insert an `email_log` row (status PENDING) for (user_id, day_number). If the unique key rejects it as a duplicate and the existing row is SENT, skip the user.
   b. **Render:** replace {{name}} and {{day}} in the template; if Gemini is enabled, ask it to personalise the body (5-second timeout); on any error use the plain render.
   c. **Send:** call `JavaMailSender` over Gmail SMTP.
   d. **Record:** update the row to SENT, or to FAILED with the error message and attempts + 1.
4. Mark users COMPLETED when the day just sent equals the highest active template day.
5. Return a summary (due, sent, failed, skipped) and log it at INFO.

**Why duplicates cannot happen**

- The UNIQUE (user_id, day_number) constraint means only one row per user per day can exist.
- The claim is written **before** the email is sent, so a second run or a second app instance sees the row and skips.
- A FAILED row is retried by updating that same row, never by inserting a new one, capped at 3 attempts.

**Edge cases to handle**

- Signup date in the future: currentDay < 1, so the user is skipped.
- No template for a day (a gap in the sequence): skip that day and log a WARN.
- A user paused mid-sequence: skipped; resumes at their real current day, missed days are not back-filled.
- The app was down on a day: days that were missed are not sent later (v1 decision, to avoid email bursts).

## Admin dashboard

Four server-rendered pages (Thymeleaf) or plain HTML pages calling the REST API with `fetch`; either works, keep one style.

| Page | Path | Shows | Actions |
|---|---|---|---|
| Overview | / | Cards: active users, sends today, failures today, completed users | "Run job now" button |
| Users | /users | Table: name, email, signup date, current day, status | Add user form, pause/resume, delete |
| Templates | /templates | Table: day, subject, active | Add and edit form with a preview of {{name}} replaced |
| Send log | /logs | Table: time, user, day, status, attempts, error | Filter by status |

**UI rules**

- Plain HTML, CSS and vanilla JavaScript; no front-end framework.
- Every form validates in the browser and shows the server's error message on 400 or 409.
- Status shown as coloured badges: ACTIVE green, PAUSED amber, COMPLETED grey, FAILED red.
- Pages work on a laptop screen at 1280 px; mobile layout is out of scope.

## Configuration and secrets

All secrets come from environment variables; `application.yml` only references them, and a `.env.example` documents them without real values.

```yaml
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/onboardiq
    username: ${DB_USER}
    password: ${DB_PASSWORD}
  jpa:
    hibernate.ddl-auto: validate
  mail:
    host: smtp.gmail.com
    port: 587
    username: ${MAIL_USER}
    password: ${MAIL_APP_PASSWORD}
    properties.mail.smtp.starttls.enable: true
onboarding:
  cron: "0 0 9 * * *"
  zone: Asia/Kolkata
  max-attempts: 3
  dry-run: false
  gemini:
    enabled: false
    api-key: ${GEMINI_API_KEY:}
```

**Rules**

- `.env`, `application-local.yml` and any key files are in `.gitignore` from the first commit.
- `MAIL_APP_PASSWORD` is a Gmail App Password (Google Account → Security → 2-Step Verification → App passwords), never the real account password.
- `dry-run: true` logs the email instead of sending it, for demos and tests.
- Schema changes go through Flyway migrations (`V1__init.sql`, `V2__seed_templates.sql`), not `ddl-auto: update`.
- Input is validated with Jakarta Bean Validation (`@Email`, `@NotBlank`, `@PastOrPresent`).

## Project structure

A standard layered Spring Boot layout (controller → service → repository), built with Maven, package `com.onboardiq`.

```
onboardiq/
├─ pom.xml
├─ .env.example
├─ docker-compose.yml          # MySQL 8 for local dev
├─ README.md
└─ src/
   ├─ main/java/com/onboardiq/
   │  ├─ OnboardIqApplication.java   # @SpringBootApplication @EnableScheduling
   │  ├─ config/        # OnboardingProperties, MailConfig, GeminiConfig
   │  ├─ domain/        # User, EmailTemplate, EmailLog, enums UserStatus, SendStatus
   │  ├─ repository/    # UserRepository, EmailTemplateRepository, EmailLogRepository
   │  ├─ dto/           # CreateUserRequest, UserResponse, TemplateRequest, JobSummary
   │  ├─ service/       # UserService, TemplateService, OnboardingService, EmailSender, TemplateRenderer, GeminiPersonalizer
   │  ├─ scheduler/     # OnboardingJob (@Scheduled)
   │  ├─ web/api/       # UserController, TemplateController, LogController, JobController
   │  ├─ web/ui/        # PageController (dashboard pages)
   │  └─ exception/     # GlobalExceptionHandler, NotFoundException, ConflictException
   ├─ main/resources/
   │  ├─ application.yml
   │  ├─ db/migration/  # V1__init.sql, V2__seed_templates.sql
   │  ├─ templates/     # index.html, users.html, templates.html, logs.html
   │  └─ static/        # css/app.css, js/app.js
   └─ test/java/com/onboardiq/
      ├─ service/       # OnboardingServiceTest, TemplateRendererTest, UserServiceTest
      └─ web/           # UserControllerTest (MockMvc)
```

**Maven dependencies:** spring-boot-starter-web, spring-boot-starter-data-jpa, spring-boot-starter-validation, spring-boot-starter-mail, spring-boot-starter-thymeleaf, mysql-connector-j, flyway-core, flyway-mysql, lombok (optional), spring-boot-starter-test, h2 (test scope).

## Testing plan

JUnit 5 with Mockito for services, MockMvc for controllers, and an H2 in-memory database for repository and job tests. `EmailSender` is mocked so tests never send real mail.

| ID | Test | Type | Expected |
|---|---|---|---|
| T-01 | User signed up today gets the Day 1 template | Unit | 1 send, log SENT |
| T-02 | Job runs twice on the same day | Integration (H2) | Second run sends 0, skipped = 1 |
| T-03 | Send throws an exception | Unit | Log FAILED, attempts = 1, job continues with next user |
| T-04 | FAILED row retried next run and succeeds | Integration | Same row updated to SENT, attempts = 2 |
| T-05 | Third failure | Integration | Not retried again |
| T-06 | Signup date in the future | Unit | Skipped |
| T-07 | PAUSED user | Unit | Skipped |
| T-08 | Last template day sent | Unit | User becomes COMPLETED |
| T-09 | {{name}} and {{day}} replaced; missing placeholder left untouched | Unit | Rendered text correct |
| T-10 | Gemini call fails or times out | Unit | Plain template sent |
| T-11 | POST /api/users with invalid email | MockMvc | 400 with error shape |
| T-12 | POST /api/users with an existing email | MockMvc | 409 |

**Manual checks before demo:** run with `dry-run: true`, add three users with signup dates of today, 2 days ago and 10 days ago, click "Run job now", and confirm the log shows Day 1, Day 3 and no send for the finished user.

## Build plan

- **Phase 0: setup.** Install JDK 17, IntelliJ IDEA Community, MySQL 8 (or Docker Desktop), Git. Create a Gmail App Password and an empty GitHub repo named `onboardiq`. Copy this document into SPEC.md.
- **Phase 1: scaffold and data layer.** Maven project, docker-compose, application.yml, .env.example, .gitignore, entities, enums, repositories, Flyway V1 and V2 (5 templates).
- **Phase 2: services and REST API.** UserService, TemplateService, DTOs, controllers (except /api/jobs/run), GlobalExceptionHandler, currentDay in the configured zone, tests T-11 and T-12.
- **Phase 3: scheduler and sending.** TemplateRenderer, EmailSender (dry-run), OnboardingService claim-then-send, OnboardingJob, POST /api/jobs/run, tests T-01 to T-09.
- **Phase 4: dashboard.** Four pages, Thymeleaf, plain CSS and vanilla JS, coloured badges, server error messages on forms.
- **Phase 5: Gemini, polish, README.** GeminiPersonalizer with a 5-second timeout and fallback (T-10); README with a Mermaid architecture diagram, setup, dry-run, the API table and screenshot placeholders.

**Working rules:** one phase per prompt; run `mvn test` and the app after each; be able to explain every class; commit after each phase with a clear message, for example `feat: scheduler with claim-then-send`.

## Acceptance criteria

- [ ] `mvn test` passes with tests T-01 to T-12
- [ ] Running the job twice in a row sends nothing the second time
- [ ] A real Gmail send works with dry-run off, using the App Password from an environment variable
- [ ] All four dashboard pages work against MySQL
- [ ] No secret appears anywhere in the Git history
- [ ] README has setup steps, the API table and screenshots
- [ ] Code pushed to github.com/saivigneshpandian/onboardiq

## Interview talking points

- **Why it exists:** "I built this onboarding flow in n8n during my internship; rebuilding it in Spring Boot showed I understand the logic, not just the tool."
- **OOP and layering:** entities, repositories, services and controllers each have one job; EmailSender is an interface so tests can mock it.
- **SQL:** the due-users query joins three tables and uses DATEDIFF and a LEFT JOIN to find users with no send yet.
- **Reliability:** claim-then-send plus a unique key means a crash or a second run cannot send twice; failures retry up to 3 times on the same row.
- **Testing:** 12 tests, including the double-run and retry cases, all without sending real mail.
