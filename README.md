# OnboardIQ

OnboardIQ is a Spring Boot service that sends each new user a day-by-day onboarding email sequence (Day 1 intro, Day 2 setup, Day 3 tips, …), tracks which day every user is on, and **guarantees no email is ever sent twice**, even if the job runs twice or two app instances run at the same moment.

It is a code-first rebuild of an onboarding automation first built in n8n. The full specification is in [SPEC.md](SPEC.md).

- Java 17, Spring Boot 3 (Web, Data JPA, Validation, Mail, Thymeleaf)
- MySQL 8 with Flyway migrations (H2 in tests)
- Daily `@Scheduled` job at 09:00 Asia/Kolkata, plus a "Run job now" button
- Gmail SMTP through `JavaMailSender`, with a dry-run mode that only logs
- Optional Google Gemini personalisation with a 5-second timeout and plain-template fallback
- Admin dashboard: plain HTML, CSS and vanilla JS calling the REST API
- 40 tests (JUnit 5, Mockito, MockMvc), 80% line coverage on the service layer

## Architecture

```mermaid
flowchart LR
    admin([Admin browser]) --> web
    subgraph app [OnboardIQ · Spring Boot]
        web[Web layer<br/>REST controllers + pages]
        job[OnboardingJob<br/>@Scheduled 09:00 IST]
        svc[User / Template / Log services<br/>validation, CRUD]
        onb[OnboardingService<br/>claim → render → send]
        repo[(Repositories · JPA)]
        sender[EmailSender<br/>+ GeminiPersonalizer]
        web --> svc
        web -- POST /api/jobs/run --> onb
        job --> onb
        svc --> repo
        onb --> repo
        onb --> sender
    end
    repo --> mysql[(MySQL 8<br/>UNIQUE user_id, day_number)]
    sender --> gmail[Gmail SMTP]
    sender -.optional.-> gemini[Gemini API]
```

### Why duplicates cannot happen

1. `email_log` has `UNIQUE (user_id, day_number)`: the database itself allows only one row per user per day.
2. **Claim, then send.** Before sending, the job inserts a `PENDING` row and commits it. A second run, or a second instance, tries the same insert, the unique key rejects it, and that run skips the user.
3. A `FAILED` send is retried by updating **the same row** with `WHERE status = 'FAILED' AND attempts < 3`, so two racing retries cannot both win, and the third failure is final.
4. If the app crashes between claiming and recording, the row stays `PENDING` and is never re-sent: a missed email is preferred over a duplicate.

The core code is [OnboardingService.java](src/main/java/com/onboardiq/service/OnboardingService.java), and the due-users query is in [EmailLogRepository.java](src/main/java/com/onboardiq/repository/EmailLogRepository.java).

## Setup

You need **JDK 17** and **Docker Desktop** (for MySQL). Maven is not required: the project includes the Maven wrapper (`mvnw` / `mvnw.cmd`).

1. Copy the example environment file and fill in your values:

   ```powershell
   Copy-Item .env.example .env
   ```

   | Variable | What it is |
   |---|---|
   | `DB_USER`, `DB_PASSWORD`, `DB_ROOT_PASSWORD` | MySQL credentials (used by Docker Compose and the app) |
   | `MAIL_USER` | The Gmail address to send from |
   | `MAIL_APP_PASSWORD` | A Gmail **App Password** (Google Account → Security → 2-Step Verification → App passwords), never your real password |
   | `ONBOARDING_DRY_RUN` | `true` logs emails instead of sending them |
   | `GEMINI_ENABLED`, `GEMINI_API_KEY` | Optional AI personalisation |

   `.env` is git-ignored. The app reads it from the folder you start it in; Docker Compose reads it too.

2. Start MySQL:

   ```powershell
   docker compose up -d
   ```

3. Run the app (Flyway creates the tables and seeds five templates on first start):

   ```powershell
   .\mvnw.cmd spring-boot:run
   ```

4. Open <http://localhost:8080>.

### Run in dry-run mode (demo)

With `ONBOARDING_DRY_RUN=true` in `.env`, emails are written to the log instead of being sent:

```
[DRY-RUN] email to=asha@example.com subject="Welcome aboard, Asha Rao!"
```

Demo check: add three users with signup dates of today, 2 days ago and 10 days ago, click **Run job now** on the Overview page, and the Send log shows Day 1 and Day 3. The user past the end of the sequence gets nothing and becomes COMPLETED. Click **Run job now** again: 0 sent, 2 skipped.

### Send real email

Set `ONBOARDING_DRY_RUN=false`, `MAIL_USER` and `MAIL_APP_PASSWORD` in `.env`, restart, add a user with your own address and today's date, and run the job.

### Tests

```powershell
.\mvnw.cmd test
```

`.\mvnw.cmd verify` also enforces at least 70% line coverage on the service layer and writes the report to `target/site/jacoco/index.html`.

| ID | Test | Where |
|---|---|---|
| T-01 | User signed up today gets the Day 1 template | `OnboardingServiceTest` |
| T-02 | Job run twice on the same day sends once (second run: sent 0, skipped 1) | `OnboardingServiceTest` |
| T-03 | Send throws: logged FAILED, attempts 1, job continues | `OnboardingServiceTest` |
| T-04 | FAILED row retried next run: same row, SENT, attempts 2 | `OnboardingServiceTest` |
| T-05 | Third failure is not retried again | `OnboardingServiceTest` |
| T-06 | Future signup date is skipped | `OnboardingServiceTest` |
| T-07 | PAUSED user is skipped | `OnboardingServiceTest` |
| T-08 | Last template day sent: user becomes COMPLETED | `OnboardingServiceTest` |
| T-09 | `{{name}}` and `{{day}}` replaced, unknown placeholders untouched | `TemplateRendererTest` |
| T-10 | Gemini error or timeout: plain template is used | `GeminiPersonalizerTest` |
| T-11 | `POST /api/users` with an invalid email: 400 with the error shape | `UserControllerTest` |
| T-12 | `POST /api/users` with an existing email: 409 | `UserControllerTest` |

Extra tests cover two job runs started at the same moment (20 users, exactly 20 sends), pausing and resuming mid-sequence, a gap in the template sequence, and users past the last day.

## Configuration

`application.yml` only references secrets; it never contains them.

```yaml
onboarding:
  cron: "0 0 9 * * *"     # daily at 09:00
  zone: Asia/Kolkata      # used for the cron and for each user's current day
  max-attempts: 3
  dry-run: ${ONBOARDING_DRY_RUN:false}
  gemini:
    enabled: ${GEMINI_ENABLED:false}
    api-key: ${GEMINI_API_KEY:}
    model: gemini-2.5-flash
    timeout: 5s
```

## REST API

Base path `/api`. All bodies are JSON. Validation errors return 400, missing records 404, duplicates 409.

| Method | Path | Purpose | Success |
|---|---|---|---|
| POST | `/api/users` | Create a user | 201 + user |
| GET | `/api/users?status=ACTIVE` | List users (optional status filter), with computed `currentDay` | 200 |
| GET | `/api/users/{id}` | One user with their send history | 200 |
| PATCH | `/api/users/{id}/status` | Set `ACTIVE` or `PAUSED` | 200 |
| DELETE | `/api/users/{id}` | Delete a user and their logs | 204 |
| POST | `/api/templates` | Create a template for a day | 201 |
| GET | `/api/templates` | List templates ordered by day | 200 |
| PUT | `/api/templates/{id}` | Update subject, body, active | 200 |
| GET | `/api/logs?status=FAILED` | Send log, newest first (optional status filter) | 200 |
| POST | `/api/jobs/run` | Run the daily job now; returns a summary | 200 |
| GET | `/api/stats` | Users by status, sends today, failures today | 200 |

Create a user:

```http
POST /api/users
Content-Type: application/json

{ "name": "Asha Rao", "email": "asha@example.com", "role": "Product Manager", "signupDate": "2026-12-10" }
```

Job summary:

```json
{ "runAt": "2026-12-12T09:00:00+05:30", "due": 42, "sent": 41, "failed": 1, "skippedAlreadySent": 3 }
```

Error shape (every endpoint):

```json
{ "timestamp": "2026-12-12T09:00:01+05:30", "status": 409, "error": "Conflict", "message": "Email already exists", "path": "/api/users" }
```

## Dashboard

| Page | Path | Shows |
|---|---|---|
| Overview | `/` | Active users, sends today, failures today, completed users; **Run job now** |
| Users | `/users` | Add user form; table with current day and status; pause, resume, delete |
| Templates | `/templates` | Day, subject, active; add and edit form with a live preview |
| Send log | `/logs` | Time, user, day, status, attempts, error; filter by status |

Status badges: ACTIVE green, PAUSED amber, COMPLETED grey, FAILED red.

### Screenshots

<!-- Replace these placeholders with real screenshots (docs/screenshots/*.png). -->

| Overview | Users |
|---|---|
| ![Overview](docs/screenshots/overview.png) | ![Users](docs/screenshots/users.png) |

| Templates | Send log |
|---|---|
| ![Templates](docs/screenshots/templates.png) | ![Send log](docs/screenshots/logs.png) |

## Project structure

```
src/main/java/com/onboardiq/
├─ OnboardIqApplication.java   @SpringBootApplication @EnableScheduling
├─ config/      OnboardingProperties, AppConfig (Clock in IST), GeminiConfig
├─ domain/      User, EmailTemplate, EmailLog, UserStatus, SendStatus
├─ repository/  UserRepository, EmailTemplateRepository, EmailLogRepository
├─ dto/         request and response records, JobSummary, ErrorResponse
├─ service/     UserService, TemplateService, LogService, OnboardingService,
│               EmailSender (+ SmtpEmailSender), TemplateRenderer,
│               GeminiClient, GeminiPersonalizer
├─ scheduler/   OnboardingJob
├─ web/api/     UserController, TemplateController, LogController, JobController
├─ web/ui/      PageController
└─ exception/   GlobalExceptionHandler, NotFound/Conflict/BadRequest exceptions
src/main/resources/
├─ application.yml
├─ db/migration/  V1__init.sql, V2__seed_templates.sql
├─ templates/     index, users, templates, logs (+ fragments)
└─ static/        css/app.css, js/app.js
```

## Design notes

- **Time zone.** A single `Clock` bean in Asia/Kolkata supplies every "today". The due-users query takes today's date as a parameter instead of using the database's `CURRENT_DATE`, so the MySQL server's zone never matters.
- **Signup date in the future** is rejected by the API (checked against the IST clock). Rows inserted another way are still safe: their current day is below 1, so no template matches.
- **Paused users** resume at their real current day; missed days are not back-filled. Days missed while the app was down are not sent later either.
- **Users past the last template day** are marked COMPLETED by the job, so they stop counting as active.
- **Gaps in the sequence** (no active template for a day) are skipped with a WARN log.
