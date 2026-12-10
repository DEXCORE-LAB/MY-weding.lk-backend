# Start My Wedding — Backend

Backend for **Start My Wedding**, a web platform that brings wedding planning in Sri Lanka
into one place: vendor discovery, bookings, budgets, payments, guests and RSVPs, gallery,
forum, an AI wedding planner, messaging and notifications.

Built with Spring Boot 4 (Java 21), MySQL 8.4 and MongoDB 8.0. The frontend is in a
separate repository (`smw-frontend`).

## Requirements

- Java 21
- Docker Desktop

## Setup

Copy the example env file in the repo root and set your own passwords:

```bash
cp .env.example .env
```

Avoid `@ : / ? #` in passwords, because they end up inside connection URLs.

`MONGO_ROOT_PASSWORD` is required. The app has no default for it and stops at startup
with "MongoDB password is not set" if it's missing.

`JWT_SECRET` signs login tokens. Each developer generates their own and never shares it
(production uses a different one). Paste the output into `.env` as one line, no quotes:

```bash
# Git Bash
openssl rand -base64 64 | tr -d '\n'
```

```powershell
# PowerShell
$b = New-Object byte[] 64; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

`EMAIL_VERIFICATION_CODE_SECRET` is the key for hashing the 6-digit email verification
codes. It is required: the app and `docker compose up` stop without it. Use your own value,
never the JWT secret. Paste the output into `.env` as one line, no quotes:

```bash
# Git Bash
openssl rand -base64 32
```

```powershell
# PowerShell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

## Run everything in Docker

From the repo root:

```bash
docker compose up -d --build
```

## Run the app from backend/ (daily development)

Start only the databases, then run the app with the `dev` profile (the default):

```bash
docker compose up -d mysql mongodb
cd backend
./mvnw spring-boot:run        # Windows: .\mvnw.cmd spring-boot:run
```

You can also run `BackendApplication` from VS Code or IntelliJ. The app reads the root
`.env` automatically.

## Emails in dev (Mailpit)

The dev profile sends every email to Mailpit, a local fake mail server. Start it with
`docker compose up -d mailpit` and read the emails at http://localhost:8025.
See `docs/backend/email-guide.md`.

Links in emails (e.g. password reset) point to `FRONTEND_URL`, which defaults to
http://localhost:5173 in dev. Set it in `.env` only if your frontend runs elsewhere.

## URLs

- Health check: http://localhost:8080/api/v1/health
- Mailpit inbox (dev emails): http://localhost:8025
- Swagger UI (dev profile only): http://localhost:8080/swagger-ui.html
- OpenAPI JSON (dev profile only): http://localhost:8080/v3/api-docs

## API error codes

Errors use one JSON shape: `{timestamp, status, error, message, path, fieldErrors?, code?}`.
Some errors carry a machine-readable `code`. The frontend should react on `code`, never on the
message text (messages may change). The key is left out when there is no code.

| Endpoint | Status | `code` | When |
|---|---|---|---|
| POST `/api/v1/auth/verify-email` | 400 | `VERIFICATION_CODE_INVALID` | wrong, expired or missing code, or unknown/disabled email (one code on purpose) |
| POST `/api/v1/auth/verify-email` | 400 | `VERIFICATION_CODE_LOCKED` | too many attempts; request a new code |
| POST `/api/v1/auth/resend-verification` | 429 | `RESEND_COOLDOWN` | a code was sent less than 60s ago; wait `Retry-After` seconds |
| POST `/api/v1/auth/register/vendor` | 429 | `VENDOR_REAPPLY_COOLDOWN` | re-apply within 60s of the last code; wait `Retry-After` seconds |
| POST `/api/v1/auth/register/vendor` | 409 | `VENDOR_APPLICATION_UNDER_REVIEW` | the application is waiting for an admin |
| POST `/api/v1/auth/login`, `/refresh` | 403 | `VENDOR_REGISTRATION_INCOMPLETE` | vendor hasn't verified the email or submitted the application |
| POST `/api/v1/auth/login`, `/refresh` | 403 | `VENDOR_PENDING_REVIEW` | vendor application under review |
| POST `/api/v1/auth/login`, `/refresh` | 403 | `VENDOR_REJECTED` | vendor application rejected; register again to re-apply |

Other errors (e.g. 409 "Email already registered", 403 "Account is disabled") have no `code`.

## Useful commands

```bash
docker compose logs -f backend   # follow backend logs
docker compose down              # stop containers, keep data
docker compose down -v           # stop and DELETE all MySQL and MongoDB data
```
