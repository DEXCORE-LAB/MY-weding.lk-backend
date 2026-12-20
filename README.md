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
| POST `/api/v1/auth/login`, `/refresh` | 403 | `EMAIL_NOT_VERIFIED` | a couple hasn't verified the email yet; fix: `/resend-verification` → `/verify-email`, then log in again |
| POST `/api/v1/vendor-applications` | 401 | `APPLICATION_TOKEN_INVALID` | `X-Vendor-Application-Token` missing, wrong, expired or already used, or the account isn't waiting for an application |
| POST `/api/v1/vendor-applications` | 409 | `VENDOR_APPLICATION_NOT_ALLOWED` | the vendor already has a profile that is pending, approved or suspended |
| POST `/api/v1/admin/vendor-applications/{id}/approve`, `/reject` | 409 | `APPLICATION_ALREADY_REVIEWED` | already approved or rejected, or another admin was first; reload the application |
| POST `/api/v1/admin/vendor-applications/{id}/approve`, `/reject` | 409 | `VENDOR_STATUS_CONFLICT` | the vendor or the account isn't waiting for a review (bad data); nothing is changed |
| Any `/api/v1/vendor/packages` endpoint | 403 | `VENDOR_NOT_APPROVED` | the vendor isn't approved (e.g. suspended) or has no vendor profile |
| POST `/api/v1/vendor/packages` | 400 | `PACKAGE_LIMIT_REACHED` | already at the limit of public packages (drafts and unpublished count) |
| PUT `/api/v1/vendor/packages/{id}` | 400 | `PACKAGE_EDIT_LIMIT_REACHED` | already edited 2 times this calendar month (Asia/Colombo) |
| PUT, DELETE `/api/v1/vendor/packages/{id}` | 400 | `PACKAGE_LOCKED` | the package has a confirmed booking |
| Any upload (incl. POST `/api/v1/vendor-applications`) | 413 | `FILE_TOO_LARGE` | file over the size limit (10 MB per file, 12 MB per request) |

Other errors (e.g. 409 "Email already registered", 403 "Account is disabled") have no `code`.
Validation errors (400) have no `code` either: use `fieldErrors[].field`.

Every 403 from `/login` and `/refresh` also clears the refresh cookie (`Set-Cookie: refresh_token=; Max-Age=0`),
and a refused `/refresh` revokes all of that user's refresh tokens. `EMAIL_NOT_VERIFIED` comes only after
the password was right: a wrong password is always the plain 401 "Invalid email or password".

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

### My vendor profile (GET `/api/v1/vendor/me`, SMW-110)

The logged-in vendor's own business and category, e.g. to build the package form. Works when the vendor
has no packages yet.

```json
{
  "id": 4,
  "businessName": "Demo Moonlight Studio",
  "district": "COLOMBO",
  "category": { "id": 2, "code": "PHOTOGRAPHER", "name": "Photographer" }
}
```

- Approved `VENDOR` only: 401 without a valid token, 403 (no `code`) for another role, 403
  `VENDOR_NOT_APPROVED` when the vendor profile (`vendor.status`) isn't `APPROVED` or doesn't exist.
- The category is returned even if an admin has since made it inactive (a vendor can't change category).
  Get its fields from `/api/v1/categories` by `code`; an inactive category isn't listed there.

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

For a private package send `"visibility": "PRIVATE"` and `"coupleUserId": 12`. PUT takes the same body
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
- The vendor has to type in `coupleUserId`, because vendors can't look up couples yet. The proper flow
  comes with messaging/booking in Sprint 3.
- `base_package_id` (a private package based on a public one) and reordering aren't built. New packages
  go last.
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
