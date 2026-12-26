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
| POST `/api/v1/auth/login`, `/register/couple`, `/register/vendor`, `/verify-email`, `/resend-verification`, `/forgot-password`, `/reset-password` | 429 | `RATE_LIMIT_EXCEEDED` | too many attempts from this IP or for this email (see "Rate limits" below); wait `Retry-After` seconds |
| POST `/api/v1/auth/register/vendor` | 409 | `VENDOR_APPLICATION_UNDER_REVIEW` | the application is waiting for an admin |
| POST `/api/v1/auth/login`, `/refresh` | 403 | `VENDOR_REGISTRATION_INCOMPLETE` | vendor hasn't verified the email or submitted the application |
| POST `/api/v1/auth/login`, `/refresh` | 403 | `VENDOR_PENDING_REVIEW` | vendor application under review |
| POST `/api/v1/auth/login`, `/refresh` | 403 | `VENDOR_REJECTED` | vendor application rejected; register again to re-apply |
| POST `/api/v1/auth/login`, `/refresh` | 403 | `EMAIL_NOT_VERIFIED` | a couple hasn't verified the email yet; fix: `/resend-verification` → `/verify-email`, then log in again |
| POST `/api/v1/vendor-applications` | 401 | `APPLICATION_TOKEN_INVALID` | `X-Vendor-Application-Token` missing, wrong, expired or already used, or the account isn't waiting for an application |
| POST `/api/v1/vendor-applications` | 409 | `VENDOR_APPLICATION_NOT_ALLOWED` | the vendor already has a profile that is pending, approved or suspended |
| POST `/api/v1/admin/vendor-applications/{id}/approve`, `/reject` | 409 | `APPLICATION_ALREADY_REVIEWED` | already approved or rejected, or another admin was first; reload the application |
| POST `/api/v1/admin/vendor-applications/{id}/approve`, `/reject` | 409 | `VENDOR_STATUS_CONFLICT` | the vendor or the account isn't waiting for a review (bad data); nothing is changed |
| Any `/api/v1/vendor/packages`, `/api/v1/vendor/bookings` or `/api/v1/vendor/portfolio` endpoint | 403 | `VENDOR_NOT_APPROVED` | the vendor isn't approved (e.g. suspended) or has no vendor profile |
| POST `/api/v1/vendor/packages` | 400 | `PACKAGE_LIMIT_REACHED` | already at the limit of public packages (drafts and unpublished count) |
| PUT `/api/v1/vendor/packages/{id}` | 400 | `PACKAGE_EDIT_LIMIT_REACHED` | already edited 2 times this calendar month (Asia/Colombo) |
| PUT, DELETE `/api/v1/vendor/packages/{id}` | 400 | `PACKAGE_LOCKED` | the package has a confirmed booking |
| POST `/api/v1/vendor/portfolio` | 400 | `PORTFOLIO_LIMIT_REACHED` | the vendor already has 12 portfolio photos; delete one first |
| Any upload (incl. POST `/api/v1/vendor-applications`) | 413 | `FILE_TOO_LARGE` | file over the size limit (10 MB per file, 12 MB per request) |
| POST `/api/v1/couple/bookings` | 400 | `WEDDING_DATE_REQUIRED` | the couple hasn't saved a wedding date |
| POST `/api/v1/couple/bookings` | 400 | `WEDDING_DATE_PASSED` | the wedding date is before today (Sri Lanka date) |
| POST `/api/v1/couple/bookings` | 400 | `TASK_PACKAGE_CHANGE_NOT_ALLOWED` | the task isn't `NO_VENDOR` (e.g. it already has a request) |
| POST `/api/v1/couple/bookings` | 400 | `PACKAGE_NOT_AVAILABLE` | the package is unpublished or deleted, or the vendor isn't approved |
| POST `/api/v1/couple/bookings` | 400 | `PACKAGE_CATEGORY_MISMATCH` | the package is for another vendor category, or the task has no category |
| POST `/api/v1/couple/bookings` | 409 | `PACKAGE_ALREADY_ON_TASK` | the couple already has a pending or accepted request for this package on another task |
| POST `/api/v1/vendor/bookings/{id}/accept` | 400 | `WEDDING_DATE_PASSED` | the booking's wedding date has passed |
| POST `/api/v1/couple/bookings/{id}/cancel`, `/api/v1/vendor/bookings/{id}/accept`, `/reject`, `/cancel` | 409 | `BOOKING_STATUS_CHANGE_NOT_ALLOWED` | the booking's status doesn't allow it (also when the other side acted first); reload the booking |
| PUT `/api/v1/couple/wedding` | 409 | `WEDDING_DATE_HAS_OPEN_REQUESTS` | clearing the date while bookings are pending or accepted; nothing is saved |
| PUT `/api/v1/couple/gallery/post` | 400 | `GALLERY_PHOTO_INVALID` | a photo id isn't the couple's, was deleted, or is listed twice |
| PUT `/api/v1/couple/gallery/post` | 409 | `GALLERY_BOOKING_REQUIRED` | the couple has no booking, or only rejected or cancelled ones |
| PUT `/api/v1/couple/gallery/post` | 409 | `GALLERY_WEDDING_DETAILS_REQUIRED` | the wedding date or district isn't saved yet |
| PUT `/api/v1/couple/gallery/post` | 409 | `GALLERY_NAMES_REQUIRED` | an old account without bride and groom names |
| POST `/api/v1/couple/gallery/photos` | 409 | `GALLERY_PHOTO_LIMIT` | the couple already has 20 stored photos, unused ones included |
| DELETE `/api/v1/couple/gallery/photos/{id}` | 409 | `GALLERY_PHOTO_IN_USE` | the photo is part of the post |
| POST `/api/v1/admin/gallery/submissions/{id}/approve`, `/reject` | 409 | `GALLERY_ALREADY_REVIEWED` | already approved or rejected, or another admin was first; reload the submission |
| POST `/api/v1/admin/forum/posts/{id}/hide` | 409 | `FORUM_POST_ALREADY_HIDDEN` | another admin hid it first; their reason is kept, reload the post |
| POST `/api/v1/forum/posts/{id}/comments`, PUT/DELETE `/api/v1/forum/posts/{id}/vote`, PUT `/api/v1/forum/comments/{id}` | 409 | `FORUM_POST_HIDDEN` | the author's own post is hidden by an admin (everyone else gets 404) |

Other errors (e.g. 409 "Email already registered", 403 "Account is disabled") have no `code`.
Validation errors (400) have no `code` either: use `fieldErrors[].field`.

Every 403 from `/login` and `/refresh` also clears the refresh cookie (`Set-Cookie: refresh_token=; Max-Age=0`),
and a refused `/refresh` revokes all of that user's refresh tokens. `EMAIL_NOT_VERIFIED` comes only after
the password was right: a wrong password is always the plain 401 "Invalid email or password".

### Rate limits (public auth endpoints)

The public auth endpoints are limited per client IP and per email (Bucket4j, kept in memory). Over a limit
the answer is **429** with `code` `RATE_LIMIT_EXCEEDED`, the message "Too many attempts. Please try again
in N seconds." and the header `Retry-After: N` (seconds; CORS exposes it, so the frontend can read it and
show a countdown). The request is refused before anything else runs: no password check, no email, and the
answer is the same for a registered and an unknown email.

| Endpoint (POST `/api/v1/auth/...`) | Per IP | Per email |
|---|---|---|
| `/login` | 30 per 15 min | 10 per 15 min |
| `/register/couple` | 10 per hour, 30 per day | 3 per hour |
| `/register/vendor` | 10 per hour, 30 per day | 3 per hour |
| `/verify-email` | 30 per 15 min | 10 per 15 min, 30 per day |
| `/resend-verification` | 10 per hour | 5 per hour, 10 per day |
| `/forgot-password` | 10 per hour | 3 per hour, 10 per day |
| `/reset-password` | 10 per hour | — (the body has no email) |

- The limits live in `backend/src/main/resources/application.properties` under `app.rate-limit.*`, e.g.
  `app.rate-limit.login.email=10/15m` or `app.rate-limit.forgot-password.email=3/1h,10/24h` (units `s`, `m`,
  `h`, `d`; with several windows every one must have room). A missing or malformed value stops the app at
  startup. `app.rate-limit.enabled=true` in every profile, dev included; only tests use smaller limits.
- Emails are counted trimmed and lowercase, so `A@x.com` and `a@x.com` share one budget. Every login
  attempt counts, right or wrong password. Requests with an invalid body (400) don't count.
- A refused request uses no budget. Tokens come back gradually (greedy refill), not all at once at the
  end of the window.
- Logs show only the rule and the path ("Rate limit LOGIN_EMAIL hit on /api/v1/auth/login"), never the IP
  or the email.

How this fits with the older rules (they all still apply, the rate limit is checked first):

- `RESEND_COOLDOWN`: under the rate limit, `/resend-verification` still answers 429 `RESEND_COOLDOWN` when
  a code was sent less than 60 seconds ago. The rate limit adds a cap on top: at most 5 codes per hour and
  10 per day for one email, so nobody can flood an inbox through this public endpoint.
- 5 tries per code: each code still locks after 5 wrong tries (`VERIFICATION_CODE_LOCKED`). With the new
  caps (10 per 15 min and 30 per day on `/verify-email`, 10 new codes per day) slow guessing goes from
  thousands of guesses a day to at most 30.
- `VENDOR_REAPPLY_COOLDOWN` (60 s on `/register/vendor`) is unchanged.

#### Client IP, proxies and Docker

- The client IP is the TCP peer address (`request.getRemoteAddr()`). The `X-Forwarded-For` header is
  **ignored**: anyone can send it, so trusting it would let a client pick a fresh IP for every request.
- When prod runs behind a reverse proxy or load balancer, every request would come from the proxy's IP and
  all users would share one IP budget. Then let Tomcat take the real IP from the proxy, and only from it:

  ```properties
  server.forward-headers-strategy=native
  # regex of the proxy addresses that may set X-Forwarded-For (example: one proxy on 10.0.0.5)
  server.tomcat.remoteip.internal-proxies=10\\.0\\.0\\.5
  ```

  `getRemoteAddr()` then returns the client's IP, and the code doesn't change.
- Docker Desktop (Windows/Mac) may show every request as coming from the same gateway IP (e.g.
  `172.18.0.1`). Local testing through Docker therefore shares **one** IP budget: if you hit a 429 while
  testing, wait `Retry-After` seconds or restart the backend (the limits are in memory).
- Before go-live, check on the prod Linux host that requests really arrive with different
  client IPs (e.g. a temporary log of `getRemoteAddr()` from two networks). If they all show the same IP,
  set up the proxy settings above before launch.

#### More than one instance

The counters are kept in memory in each backend instance, which is right for the one instance we run
today. With two or more instances behind a load balancer each one counts on its own, so the real limit
becomes N times higher. Then the buckets need a shared store: Bucket4j's `ProxyManager` with Redis or
JDBC (MySQL). Redis isn't decided yet; this is a later decision, not part of SMW-106.

### Couple sign-up (POST `/api/v1/auth/register/couple`)

Public, no login. Body (JSON):

```json
{
  "email": "nimali.kasun@example.com",
  "password": "Password1",
  "brideName": "Nimali",
  "groomName": "Kasun",
  "phone": "077 123 4567",
  "acceptedTerms": true
}
```

- `email`: valid email, max 255. `password`: 8–72 characters, at most 72 UTF-8 bytes, at least one
  letter and one number. There is no `fullName` and no `confirmPassword` (the frontend checks that one).
- `brideName`, `groomName`: required, trimmed, 1–60 characters each.
- `phone`: required, a Sri Lankan mobile number. Accepted: `+94 77 123 4567`, `+94771234567`,
  `0771234567`, `771234567`, with spaces or hyphens (e.g. `077-123-4567`). Always stored and returned
  as `+947XXXXXXXX`. Landlines are refused.
- `acceptedTerms`: must be `true`. `false` or a missing key both give "must be accepted". The server
  saves the time it was accepted.

**201** returns the user (no login, no cookie) and emails a 6-digit verification code:

```json
{
  "id": 42, "email": "nimali.kasun@example.com", "role": "COUPLE",
  "fullName": "Nimali & Kasun", "phone": "+94771234567", "status": "ACTIVE",
  "emailVerified": false, "createdAt": "2026-12-20T10:00:00Z", "vendorStatus": null,
  "brideName": "Nimali", "groomName": "Kasun"
}
```

**400** has one `fieldErrors` entry per problem, e.g. `{"field": "phone", "message": "must be a Sri Lankan
mobile number, e.g. +94 77 123 4567"}`. The order is not fixed and one field can appear twice (e.g. a
password that is too short and has no number), so the frontend must group the messages by `field`.

**409** "Email already registered" (no `code`) for any email that already has an account.

The couple can't log in until the email is verified (403 `EMAIL_NOT_VERIFIED`, see the table above).

Dev note: couple accounts made before this change that never verified their email now get
`EMAIL_NOT_VERIFIED` on login. Use `/resend-verification` with their email, read the code in Mailpit and
send it to `/verify-email`. The seeded demo couple is already verified.

### Vendor application (POST `/api/v1/vendor-applications`)

Public, no login: the vendor sends the `applicationToken` from `/auth/verify-email` in the
`X-Vendor-Application-Token` header. The body is `multipart/form-data`:

- `data`: JSON with `businessName`, `phone`, `category` (code from `/categories`), `district`
  (code, e.g. `COLOMBO`), optional `description` and `socialLink` (https only). Send it as a
  `Blob` with type `application/json`, not as a plain text field.
- `proof`: optional PDF, max 10 MB. Leave the part out when no file is chosen.
- A PDF or a `socialLink` is required. Proof problems come back as `fieldErrors` on `proof`;
  a PDF over 10 MB gets 413 `FILE_TOO_LARGE`.
- The PDF is checked by its content (`%PDF-`), then stored in private document storage: it never
  gets a URL, and only its key is saved. An application with a PDF marks the vendor as
  `verified_document`.

Success is `201 {"applicationId": 12, "status": "PENDING"}`.

### Admin: vendor applications (`/api/v1/admin/vendor-applications`)

Needs an `ADMIN` access token: 401 without a login, 403 for other roles.

- GET `/api/v1/admin/vendor-applications` lists applications, newest first. Optional `status`
  (`PENDING`, `APPROVED`, `REJECTED`; leave it out for all), `page` (from 0) and `size` (1 to 50,
  default 20).
- GET `/api/v1/admin/vendor-applications/{id}` returns one application with the vendor's details and
  `previousApplications`. 404 if it doesn't exist.
- GET `/api/v1/admin/vendor-applications/{id}/proof` streams the PDF (`application/pdf`, inline).
  404 if the application is unknown, has no PDF, or the file is missing. A plain link or
  `<iframe src>` can't send the token and gets 401: use `fetch` with the token, then open a blob URL.
- POST `/api/v1/admin/vendor-applications/{id}/approve` (no body) and
  POST `/api/v1/admin/vendor-applications/{id}/reject` with
  `{"reasons": ["DOCUMENT_UNCLEAR"], "note": "optional, max 500"}` answer
  `200 {"id": 12, "status": "APPROVED", "reviewedAt": "..."}`. At least one reason is needed, and
  `OTHER` needs a note (400 `fieldErrors` on `reasons` / `note`).
- After the review is saved, the vendor gets an email: "approved" with a link to
  `<FRONTEND_URL>/login`, or "not approved" with the text of each reason, the note and a link to
  `<FRONTEND_URL>/register/vendor` to apply again. A failed email is only logged (with the
  application id) and never turns the 200 into an error.
- `hasProof` says whether a PDF was sent. The storage key is never in a response.
- `rejectionReasons` are codes: `DOCUMENT_UNCLEAR`, `DOCUMENT_INVALID`, `SOCIAL_LINK_NOT_BUSINESS`,
  `DETAILS_MISMATCH`, `OTHER`.

#### Known limits

- Old applications show the vendor's **current** business details (name, category, district, ...):
  a re-apply overwrites them. The link, PDF and review result are kept per application.
- Approving also accepts the PDF: the vendor gets the "Verified" badge. If the PDF is bad, reject the
  application, even when the social link is fine.

### Public vendor responses (GET `/api/v1/vendors`, `/api/v1/vendors/{id}`)

Both return only `APPROVED` vendors. Trust details are never made up:

- `verifiedDocument`: `true` only when the vendor is approved and sent a PDF proof with the
  application. Show the "Verified" badge only then; social-link-only vendors get `false`.
- `averageRating` is `null` and `reviewCount` is `0` until reviews exist. Treat null / 0 as
  "no data" and hide that part.
- There is no orders field yet (bookings aren't built). Hide "successful orders".

### My vendor profile (GET / PUT `/api/v1/vendor/me`, SMW-110 + SMW-121)

The logged-in vendor's own business profile: for the package form (SMW-110) and the business profile
page (SMW-121). Works when the vendor has no packages yet.

```json
{
  "id": 4,
  "businessName": "Demo Moonlight Studio",
  "district": "COLOMBO",
  "category": { "id": 2, "code": "PHOTOGRAPHER", "name": "Photographer" },
  "description": "Candid wedding photos",
  "phone": "+94770000004",
  "email": "demo.vendor04@example.com",
  "address": "No. 4, Demo Road, Colombo 03",
  "websiteUrl": null,
  "facebookUrl": null,
  "instagramUrl": null,
  "verifiedDocument": false
}
```

- Empty fields come back as `null`. `email` is the login email. `verifiedDocument` follows the public
  Verified badge rule (approved + PDF proof).
- `PUT` replaces all 7 editable fields, so always send all of them; a blank or missing optional field is
  cleared. Returns 200 with the same body as `GET`.

```json
{
  "description": "Candid wedding photos",
  "phone": "+94771234567",
  "district": "KANDY",
  "address": "12 Lake Road, Kandy",
  "websiteUrl": "https://studio.example.com",
  "facebookUrl": "",
  "instagramUrl": ""
}
```

- Rules (shared with the vendor application, `VendorFieldRules`): `phone` required, 9 to 15 digits with
  an optional leading `+` (no spaces); `district` required, a district code; `description` max 2000;
  `address` max 255; links optional, max 255, must start with `https://`.
- 400 `Validation failed` with `fieldErrors` for a bad field. An unknown district code fails reading the
  JSON (400 "Malformed request body"), like a bad package visibility.
- Business name, category, email, the badge and the status can't be changed here; if sent, they are
  ignored. A business name change needs admin review and is in the backlog.
- The map pin (latitude/longitude) isn't editable yet, so it stays where it was when the address changes.
- Demo vendors get test phones `+947700000NN` (NN = vendor number). An old dev database without them gets
  them on the next start (only empty phones are filled).

- Approved `VENDOR` only: 401 without a valid token, 403 (no `code`) for another role, 403
  `VENDOR_NOT_APPROVED` when the vendor profile (`vendor.status`) isn't `APPROVED` or doesn't exist.
- The category is returned even if an admin has since made it inactive (a vendor can't change category).
  Get its fields from `/api/v1/categories` by `code`; an inactive category isn't listed there.

### Vendor portfolio (SMW-122)

| Endpoint | Who | Answer |
|---|---|---|
| GET `/api/v1/vendors/{id}/portfolio` | anyone, no login | 200 `[{id, url, caption, createdAt}]`, `[]` without photos; 404 "Vendor not found" if the vendor isn't approved |
| POST `/api/v1/vendor/portfolio` (multipart `file`, optional `caption`) | approved `VENDOR` | 201 `{id, url, caption, createdAt}` |
| DELETE `/api/v1/vendor/portfolio/{id}` | approved `VENDOR` | 204; 404 "Photo not found" for an unknown id or another vendor's photo |

```json
[{"id": 7, "url": "http://localhost:8080/api/v1/dev-files/portfolio/3f2a....jpg",
  "caption": "Kandy reception", "createdAt": "2026-12-25T06:30:00Z"}]
```

- The vendor's own list is the public GET with the id from GET `/api/v1/vendor/me`.
- Order: `createdAt`, then `id` (oldest first), so it never changes. At most 12 photos; a 13th gives 400
  `PORTFOLIO_LIMIT_REACHED`. The count is checked again under a lock on the vendor row, so two uploads at
  the same moment can't pass 12.
- `file`: JPEG, PNG or WebP, checked by its content (not the name), up to 5 MB, else 400 with the storage's
  message. Over 10 MB: 413 `FILE_TOO_LARGE`. A missing file gives 400 "File is empty".
- `caption`: trimmed, up to 100 characters (else 400 "Validation failed" with `fieldErrors[caption]`). Blank or
  missing is saved as `null`.
- Errors come in this order: 403 `VENDOR_NOT_APPROVED`, the 12-photo limit, the caption, then the file. Nothing
  is stored before those checks pass.
- `url` expires (60 minutes on S3); never store it, read the list again. Only the storage key is saved.
- Files: stored in `portfolio/` before the row is saved. If the save fails or the limit is reached under the lock,
  the stored file is deleted again. On delete, the row goes first and the file only after the commit; if the file
  delete fails, the photo is still gone and the log line has only the photo id (the file stays as an orphan).
- 401 without a valid token and 403 (no `code`) for another role on POST and DELETE.

### Packages (SMW-109)

| Endpoint | Who | Success |
|---|---|---|
| GET `/api/v1/vendor/packages` | approved `VENDOR` | 200, all my packages (every status, not deleted ones) |
| POST `/api/v1/vendor/packages` | approved `VENDOR` | 201, the new package as `DRAFT` |
| GET `/api/v1/vendor/packages/{id}` | approved `VENDOR` | 200 |
| PUT `/api/v1/vendor/packages/{id}` | approved `VENDOR` | 200 |
| DELETE `/api/v1/vendor/packages/{id}` | approved `VENDOR` | 204, no body (soft delete) |
| POST `/api/v1/vendor/packages/{id}/publish` | approved `VENDOR` | 200, no request body needed |
| POST `/api/v1/vendor/packages/{id}/unpublish` | approved `VENDOR` | 200, no request body needed |
| GET `/api/v1/vendors/packages?ids=6,8` | everyone, token optional | 200, compare 1 to 4 packages |
| GET `/api/v1/couple/packages` | `COUPLE` | 200, private packages made for me |

Except for compare: 401 without a valid token, 403 (no `code`) for another role. Vendor endpoints also
answer 403 `VENDOR_NOT_APPROVED` when the vendor isn't approved, e.g. suspended while logged in.
Another vendor's package is always 404 "Package not found", the same as an unknown id.

#### Create and edit

POST body for a public package:

```json
{
  "name": "Full Day Coverage",
  "description": "From the bride's dressing to the going away",
  "price": 85000,
  "advancePercent": 15,
  "visibility": "PUBLIC",
  "attributes": { "coverage_hours": "8", "album_included": "true" }
}
```

For a private package send `"visibility": "PRIVATE"` and `"coupleUserId": 12`. The couple must be an
active couple account that sent this vendor a booking request (any status); otherwise it's 400 with
`fieldErrors[coupleUserId]` "Unknown couple" (SMW-134). Vendors get the ids from
`GET /api/v1/vendor/booking-couples` (see Bookings). PUT takes the same body
without `visibility` and `coupleUserId` (they can't change) and replaces everything: an attribute you
leave out is removed.

- `name`: required, max 120. `description`: optional, max 2000. `price`: total in LKR, above 0, max 2
  decimals. `advancePercent`: whole number, 10 to 20.
- `attributes`: keys from `/api/v1/categories` for the vendor's own category, values always as text.
- Wrong fields give 400 with `fieldErrors`, e.g. `price`, `coupleUserId` or `attributes.coverage_hours`.

This is the 201 answer. The other vendor endpoints (except DELETE) use the same shape; the list is an array of it:

```json
{
  "id": 41,
  "name": "Full Day Coverage",
  "description": "From the bride's dressing to the going away",
  "price": 85000,
  "advancePercent": 15,
  "visibility": "PUBLIC",
  "coupleUserId": null,
  "coupleNames": null,
  "status": "DRAFT",
  "locked": false,
  "displayOrder": 2,
  "editsLeftThisMonth": null,
  "attributes": [
    { "key": "coverage_hours", "label": "Coverage", "dataType": "INTEGER", "unit": "hours", "value": "8" },
    { "key": "album_included", "label": "Album included", "dataType": "BOOLEAN", "unit": null, "value": "true" }
  ],
  "createdAt": "2026-12-15T09:26:06.508114Z",
  "updatedAt": "2026-12-15T09:26:06.508114Z"
}
```

`status` is `DRAFT`, `PUBLISHED` or `UNPUBLISHED`. `editsLeftThisMonth` is `null` when edits don't count.
`coupleNames` (`{"brideName": ..., "groomName": ...}`) is only set on private packages. It is `null` if the
couple's account is gone, and both names are `null` for accounts made before couple names existed.

#### Compare and the couple's private packages

Both answer with a list of this shape (a couple without private packages gets `[]`):

```json
[
  {
    "id": 8,
    "vendorId": 5,
    "vendorBusinessName": "Demo Frame and Light Photography",
    "categoryCode": "PHOTOGRAPHER",
    "name": "Coastal Package",
    "description": null,
    "price": 120000.00,
    "advancePercent": 15,
    "privatePackage": false,
    "attributes": [
      { "key": "coverage_hours", "label": "Coverage", "dataType": "INTEGER", "unit": "hours", "value": "8" }
    ]
  }
]
```

#### Rules

- **Package limit:** 3 public packages on the Free plan (6 on Pro, not built yet). Drafts and unpublished
  ones count; private and deleted ones don't. Over the limit: 400 `PACKAGE_LIMIT_REACHED`.
- **Edits:** 2 per package per calendar month (Asia/Colombo), then 400 `PACKAGE_EDIT_LIMIT_REACHED`.
  Editing a draft or a private package doesn't count, and neither does publish or unpublish.
- **Locked packages** (confirmed booking): edit and delete give 400 `PACKAGE_LOCKED`. Publish and
  unpublish still work.
- **Unpublish** leaves a draft as a draft.
- **Compare:** 1 to 4 ids, else 400. An id is visible when the package is published, not deleted, from an
  approved vendor, and public or made for the logged-in couple. If **any** id isn't visible, the whole
  request is 404 "Package not found". Results come in the order of `ids`; a repeated id comes back once.
- **The couple's list** has only their own private, published packages from approved vendors.

#### Known limits

- Everyone gets the Free limit of 3. It comes from the `PackagePlanLimit` port, and its only adapter,
  `FreePlanPackageLimit`, always returns 3. The subscription module must replace that adapter.
- Until messaging exists, a vendor can only make a private package for a couple who sent them a booking
  request (LP, SMW-134). Private packages made before that rule can still be edited.
- `base_package_id` stays empty (LP, SMW-134: a private copy only fills in the form) and reordering isn't
  built. New packages go last.
- Nothing locks a package yet; the booking module will.
- On public paths an expired or invalid token counts as no token, so compare returns 404 for a couple's
  own private package. The frontend (SMW-110) must refresh the token before calling compare when the user
  is logged in, or retry once after a refresh.

#### For other modules

Read packages only through `PackageLookup` in `modules/vendor/service`, never through vendor entities or
repositories:

```java
Optional<PackageForTask> found = packageLookup.findForTask(packageId, coupleUserId);
```

It is empty when the package doesn't exist or is private for another couple. Deleted, unpublished and
not-approved-vendor packages are still returned, so check `deleted()`, `published()` and `vendorApproved()`.

`packageLookup.findForBooking(packageId, coupleUserId)` returns `PackageForBooking`: the same fields plus
`description` and `advancePercent`, with the same visibility rule.

### Bookings (SMW-133)

A couple sends a booking request for a package from one of their tasks. The vendor accepts or rejects it.
Either side can cancel for free before payment. Payment, and with it `CONFIRMED` and `COMPLETED`, comes
later (Sprint 4).

| Endpoint | Who | Success |
|---|---|---|
| POST `/api/v1/couple/bookings` | `COUPLE` | 201, the new booking as `PENDING` |
| GET `/api/v1/couple/bookings` | `COUPLE` | 200, all my bookings, newest first (array) |
| GET `/api/v1/couple/bookings/{id}` | `COUPLE` | 200 |
| POST `/api/v1/couple/bookings/{id}/cancel` | `COUPLE` | 200, `CANCELLED`, no request body |
| GET `/api/v1/vendor/bookings?status=PENDING&status=ACCEPTED&page=0&size=20` | approved `VENDOR` | 200, `PageResponse`, newest first |
| GET `/api/v1/vendor/bookings/{id}` | approved `VENDOR` | 200 |
| POST `/api/v1/vendor/bookings/{id}/accept` | approved `VENDOR` | 200, `ACCEPTED`, no request body |
| POST `/api/v1/vendor/bookings/{id}/reject` | approved `VENDOR` | 200, `REJECTED`, no request body |
| POST `/api/v1/vendor/bookings/{id}/cancel` | approved `VENDOR` | 200, `CANCELLED`, no request body |
| GET `/api/v1/vendor/booking-couples` | approved `VENDOR` | 200, couples who sent me a request (array, SMW-134) |

401 without a valid token, 403 (no `code`) for another role, and 403 `VENDOR_NOT_APPROVED` for a vendor
who isn't approved. Another couple's or another vendor's booking is 404 "Booking not found", the same as
an unknown id. The vendor list: `status` can repeat (none = all statuses), `page` 0 or more, `size` 1 to 50
(default 20); anything else is 400.

POST body: `{ "taskId": 12, "packageId": 41 }`. Both are required (400 with `fieldErrors`).

The couple's answer (the vendor's is different, see below):

```json
{
  "id": 7,
  "status": "PENDING",
  "taskId": 12,
  "packageId": 41,
  "packageName": "Full Day Coverage",
  "packageDescription": "From the bride's dressing to the going away",
  "price": 85000.00,
  "bookingFeePercent": 15,
  "bookingFee": 12750.00,
  "vendorId": 4,
  "vendorBusinessName": "Demo Moonlight Studio",
  "categoryCode": "PHOTOGRAPHER",
  "weddingDate": "2027-12-04",
  "cancelledBy": null,
  "requestedAt": "2026-12-23T08:15:02.120Z",
  "respondedAt": null,
  "cancelledAt": null,
  "updatedAt": "2026-12-23T08:15:02.120Z"
}
```

The vendor gets no `taskId`, `vendorId`, `vendorBusinessName` or couple id. Instead it gets
`"coupleNames": { "brideName": "...", "groomName": "..." }` (both `null` when the couple hasn't added
names). Everything else is the same.

- `status`: `PENDING`, `ACCEPTED`, `REJECTED` or `CANCELLED` today (`CONFIRMED` and `COMPLETED` exist for
  payment). `cancelledBy`: `COUPLE` or `VENDOR`.
- The package name, description, price, percent, vendor name and category are copied when the request is
  sent, so later package edits don't change the booking. `bookingFee` = price × percent ÷ 100, 2 decimals
  (half up).
- `taskId` is `null` when the couple deleted the task later.

`GET /api/v1/vendor/booking-couples` is for choosing the couple of a private package. Every couple who sent
this vendor a request (any status) comes once, newest request first, with the wedding date of that latest
request. No email or phone:

```json
[
  { "coupleUserId": 12, "coupleNames": { "brideName": "Nimali", "groomName": "Kasun" }, "weddingDate": "2027-12-04" }
]
```

`coupleNames` is `null` if the account is gone; both names are `null` for accounts without names.

#### Rules

- **Sending a request** needs: the couple's own task (404), a wedding date that isn't in the past (Sri Lanka
  date), a `NO_VENDOR` task, and a published package of an approved vendor in the task's category
  (Navodya's package rules). The same package can't be on two active requests of one couple. Codes are in
  the error table.
- The task follows the booking: request → `AWAITING_VENDOR`; accept → `AWAITING_PAYMENT`; reject or cancel
  → back to `NO_VENDOR`, with the package and price cleared.
- Accept and reject work only on `PENDING`; cancel works on `PENDING` and `ACCEPTED`. Anything else, also
  when the other side acted first, is 409 `BOOKING_STATUS_CHANGE_NOT_ALLOWED`. The vendor can't accept after
  the wedding date (400 `WEDDING_DATE_PASSED`).
- An accepted booking doesn't block the vendor's date. Only payment will.
- **Wedding date changes** (PUT `/api/v1/couple/wedding`): a new date is copied to every `PENDING` and
  `ACCEPTED` booking, and an `ACCEPTED` one goes back to `PENDING` (the vendor must accept the new date).
  Clearing the date while such bookings exist is 409 `WEDDING_DATE_HAS_OPEN_REQUESTS`, and nothing is saved.
- **Deleting a task** with a request (`AWAITING_VENDOR` or `AWAITING_PAYMENT`) is refused: 400
  `TASK_DELETE_NOT_ALLOWED`, "Cancel the booking request first."
- Two requests, actions or date changes at the same moment are made safe by row locks and two unique keys:
  the second one waits, then gets the answer for the new state.

#### Known limits

- No notifications or messages yet: the vendor sees new requests only on the bookings page.
- No payment, so nothing becomes `CONFIRMED` and no package gets `locked`.
- Old bookings are never deleted or expired.

### Wedding gallery: couple side (SMW-137)

Couples only (401 without a valid token, 403 for another role). Codes are in the error table.

| Endpoint | Answer |
|---|---|
| GET `/api/v1/couple/gallery/post` | 200 `{postId, canPost, blockedReason, published, submission, unusedPhotos}`; `postId` (for the public link) is null until a version is approved |
| PUT `/api/v1/couple/gallery/post` `{style, story, photoIds}` | 200, the same shape |
| DELETE `/api/v1/couple/gallery/post` | 204, 404 without a post |
| POST `/api/v1/couple/gallery/photos` (multipart `file`) | 201 `{id, url}` |
| DELETE `/api/v1/couple/gallery/photos/{id}` | 204, 404 |

- One post per couple. Every save makes a new version that waits for an admin; `published` stays public
  until an admin approves a newer one. `submission` is the version that is waiting or rejected.
- Upload photos one at a time, then send their ids in order (1 to 10, the first is the cover).
- A couple can store 20 photos. Uploads that were never saved count too; `unusedPhotos` lists them, so they can
  be used or deleted.
- Names, wedding date and district are copied from the account when the couple saves.
- Posting and editing need a `PENDING`, `ACCEPTED`, `CONFIRMED` or `COMPLETED` booking. If it's cancelled
  later, the published post stays public.
- A save deletes uploaded photos that no version uses. Files are deleted only after the database commit.

### Wedding gallery: admin review and public pages (SMW-137)

| Endpoint | Who | Answer |
|---|---|---|
| GET `/api/v1/admin/gallery/submissions?status=&page=&size=` | admin | 200, a page, newest first; without `status` all of them |
| GET `/api/v1/admin/gallery/submissions/{id}` | admin | 200 `{submission, reviewedAt, published}`, 404 |
| POST `/api/v1/admin/gallery/submissions/{id}/approve` | admin | 200, the same shape, 404, 409 |
| POST `/api/v1/admin/gallery/submissions/{id}/reject` `{reason}` | admin | 200, the same shape, 400, 404, 409 |
| GET `/api/v1/gallery/posts?page=&size=` | everyone | 200, a page of `{id, brideName, groomName, weddingDate, district, style, coverUrl}`, latest approval first |
| GET `/api/v1/gallery/posts/{id}` | everyone | 200, the same without `coverUrl`, plus `story` and `photoUrls` (the first is the cover); 404 |

- The public endpoints return approved content only. A waiting or rejected version is never there.
- Every couple save has a new submission id. The old id is 404, so an admin can't approve something they haven't seen.
- `published` is the public version to compare an edit with; null when there is none.
- Approving an edit replaces the public version and deletes the photos only the old one used. Rejecting changes
  nothing public. `reason` is required (up to 500 characters), and the couple sees it.

## Tests

Testcontainers tests start their own MySQL/MongoDB, so stop the dev databases first on an 8 GB PC:

```powershell
cd backend
.\mvnw.cmd test "-DargLine=-Xmx256m -XX:TieredStopAtLevel=1"
```

`src/test/resources/spring.properties` keeps at most 4 Spring test contexts in memory (default 32), so the whole suite fits in that 256 MB heap.

## Useful commands

```bash
docker compose logs -f backend   # follow backend logs
docker compose down              # stop containers, keep data
docker compose down -v           # stop and DELETE all MySQL and MongoDB data and the private documents (vendor PDFs)
```
