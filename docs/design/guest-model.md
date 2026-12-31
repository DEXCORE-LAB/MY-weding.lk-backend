# Guest, household and invitation model (SMW-75)

How guests, households and invitations with RSVP will be stored. The guest list, RSVP and
seating APIs (later tasks) follow this.

Written by DW, approved by LP on 26 Nov 2026.

## 1. Tables

All tables are in MySQL. Entities extend `BaseEntity` (`id BIGINT` auto increment +
`created_at`, `updated_at`).

| Table | Module | Purpose |
|---|---|---|
| household | `modules/guest` | A family or group of guests, belongs to one couple |
| guest | `modules/guest` | One person on the guest list, with their own RSVP status and table |
| invitation | `modules/invitation` | One invitation (and RSVP link) per household, plus the RSVP note |

A single guest is a household of one, so every guest gets an invitation the same way.

```mermaid
erDiagram
    users ||--o{ household : "couple has"
    household ||--o{ guest : contains
    household ||--o| invitation : gets
```

- The couple is a `users` row with role COUPLE. One shared COUPLE account per couple for now.
- `household` → `users` and `invitation` → `household` cross module boundaries. In Java they
  are plain `Long` fields (`coupleUserId`, `householdId`), not entity links (architecture
  rule 1). The foreign keys are still in the database.
- `guest` → `household` is inside one module, so `Guest` has a `@ManyToOne(fetch = LAZY)`
  `household` field, like `VendorPackage` → `Vendor`. Guest list queries need the household
  anyway (couple, side, name), and a join in JPQL is simpler than loading ids by hand.
- Enums are stored as VARCHAR: `@Enumerated(EnumType.STRING)` + `@JdbcTypeCode(SqlTypes.VARCHAR)`.

### household
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| couple_user_id | BIGINT | NOT NULL, FK users, ON DELETE CASCADE, indexed |
| name | VARCHAR(100) | NOT NULL, e.g. "Perera family" |
| type | VARCHAR(10) | NOT NULL, default HOUSEHOLD. HOUSEHOLD, FRIEND or OTHER (SMW-159). FRIEND and OTHER hold exactly one guest |
| side | VARCHAR(10) | NOT NULL, BRIDE, GROOM or BOTH |
| contact_email | VARCHAR(255) | Nullable, where the invitation email goes |
| contact_phone | VARCHAR(20) | Nullable, for WhatsApp / calls |
| notes | VARCHAR(500) | Nullable, couple's own notes |

The service checks that `couple_user_id` belongs to a COUPLE user (the DB can't).

### guest
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| household_id | BIGINT | NOT NULL, FK household, ON DELETE CASCADE |
| full_name | VARCHAR(100) | NOT NULL |
| phone | VARCHAR(20) | Nullable |
| email | VARCHAR(255) | Nullable |
| side | VARCHAR(10) | NOT NULL, BRIDE, GROOM or BOTH (the UI fills in the household's side) |
| rsvp_status | VARCHAR(10) | NOT NULL, default PENDING. PENDING, ACCEPTED, DECLINED, MAYBE |
| rsvp_updated_by | VARCHAR(10) | Nullable, COUPLE or GUEST: who made the last status change |
| rsvp_updated_at | DATETIME(6) | Nullable, when the last status change was made |
| table_label | VARCHAR(30) | Nullable, e.g. "Table 7" |

Index `(household_id, rsvp_status)`: it serves the FK and "guests by status" queries.

DB checks:
- `chk_guest_table`: `table_label IS NULL OR rsvp_status = 'ACCEPTED'`. Only confirmed guests
  get a table.
- `chk_guest_rsvp_updated`: `rsvp_updated_by` and `rsvp_updated_at` are both null or both set.

### invitation
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| household_id | BIGINT | NOT NULL, unique (one per household), FK household, ON DELETE CASCADE |
| token | VARCHAR(64) | NOT NULL, unique, binary collation (see 3). The RSVP link |
| status | VARCHAR(10) | NOT NULL, default DRAFT. DRAFT or SENT: only says if it was emailed |
| sent_at | DATETIME(6) | Nullable, last time it was emailed |
| rsvp_deadline | DATE | Nullable (no deadline). Link closes at the end of this day, Asia/Colombo |
| rsvp_message | VARCHAR(500) | Nullable, note from the household with their answers |
| first_responded_at | DATETIME(6) | Nullable, first time the household answered |
| last_responded_at | DATETIME(6) | Nullable, last time the household answered |

DB checks:
- `chk_invitation_sent`: `(status = 'DRAFT' AND sent_at IS NULL) OR (status = 'SENT' AND sent_at IS NOT NULL)`.
- `chk_invitation_responded`: `first_responded_at` and `last_responded_at` are both null or
  both set, and `first_responded_at <= last_responded_at`.

## 2. Why no rsvp_response table

With per-guest answers on `guest`, a separate response row would only hold a message and
two dates, always exactly one per invitation. So these three columns go on `invitation`
instead: no extra table, no one-to-one join, no unique key to keep in sync.

Not stored, because they can be derived:
- Household answer and number of people coming = count of the household's ACCEPTED guests.
- Whether the household answered through the link = `first_responded_at IS NOT NULL`.
- `max_guests`: with only listed guests (no plus-ones), it's the number of guests in the
  household. Plus-ones come later and will add a column then.

## 3. The RSVP link (token)

- Created together with the invitation: 32 random bytes from `SecureRandom`, URL-safe Base64
  without padding (43 characters, like `RefreshTokenService`). Stored as is, not hashed, so
  the couple can copy the link for WhatsApp at any time. Hashing stays for login tokens only.
- Link: `/rsvp/<token>`. `/api/v1/rsvp/**` is already public in `PublicEndpoints`.
- Unique index on `token`. The column uses `utf8mb4_bin` so the lookup is case-sensitive
  (Base64 uses upper and lower case; the default collation ignores case).
- "Regenerate link" saves a new token in the same row. The old link stops working at once.
  It doesn't change `status` or send an email by itself.
- The token must never be logged, put in error messages or returned to anyone but the couple.

## 4. RSVP rules

| Rule | How it's stored | How it's checked |
|---|---|---|
| Per-guest answer | `guest.rsvp_status` | The RSVP page lists the household's guests; each gets yes / no / maybe |
| Only listed guests | No plus-one columns | The RSVP API only accepts the household's own guest ids |
| Change until the deadline | `invitation.rsvp_deadline` | Service: open while today in Asia/Colombo ≤ deadline (or no deadline). After it the page shows the answers read-only: "RSVP closed, please contact the couple" |
| Latest change wins | `rsvp_updated_by` + `rsvp_updated_at` on guest | Set on every status change, by the couple (COUPLE) or through the link (GUEST) |
| Table only for confirmed guests | `guest.table_label` | `chk_guest_table` + service. When a guest stops being ACCEPTED, the same update clears `table_label` (otherwise the check fails) |
| Response times | `first_responded_at`, `last_responded_at` | Set by the RSVP API on each answer through the link |
| Table and chair counts | Not stored here | Come from the couple's accepted reception hall vendor (booking module, later) |

## 5. ON DELETE

| FK | ON DELETE | Why |
|---|---|---|
| household.couple_user_id → users | CASCADE | A guest list only makes sense with its couple |
| guest.household_id → household | CASCADE | Guests belong to their household |
| invitation.household_id → household | CASCADE | Deleting a household also deletes its invitation, even a sent one. The UI asks for confirmation; the old link then shows "not found" |

The CHECKs don't use any FK column, so MySQL allows these actions (it forbids ON DELETE on
columns used in a CHECK).

## 6. Migrations

Timestamps are the real time when each file is written, later than every existing file
(newest today: `V202611261003__vendor_create_package_tables.sql`).

1. `V<yyyyMMddHHmm>__guest_create_household_and_guest_tables.sql`
2. `V<yyyyMMddHHmm>__invitation_create_invitation_table.sql`

## 7. Open questions

- `rsvp_deadline` is per invitation, so households could get different deadlines. Is that
  wanted, or should the UI always set the same date for all of a couple's invitations?
- Existing tables `users` and `refresh_tokens` are plural. The singular rule is for new tables
  only, and those two are not renamed. Correct?

## 8. Decisions (LP, 26 Nov)

- One invitation per household; a single guest is a household of one.
- Per-guest RSVP: yes / no / maybe for each listed guest.
- Household has `contact_email` and `contact_phone` (both nullable).
- ON DELETE CASCADE from `users` down to household, guest and invitation.
- The RSVP token is stored as is, not hashed (hashing is for login tokens only). It is created
  with the invitation, always present, and can be copied at any time. "Regenerate link"
  replaces it. Never log it.
- DRAFT / SENT only says whether the invitation was emailed; `sent_at` is set when emailed.
- Guests can change their RSVP until the deadline. After it, answers are read-only with
  "RSVP closed, please contact the couple". `rsvp_deadline` is a DATE, closing at the end of
  that day in Asia/Colombo. Checked in the service.
- Only listed guests in Sprint 1, no plus-ones.
- Latest change wins: `rsvp_updated_by` (COUPLE / GUEST) and `rsvp_updated_at` on guest.
- Deleting a household with a sent invitation is not blocked; the UI asks for confirmation.
- One shared COUPLE account per couple for now.
- Singular table names (team rule): household, guest, invitation.
- Don't store what can be derived (people coming, household answer).
- No `rsvp_response` table: the RSVP message and response times are columns on `invitation`
  (see 2).
- No `max_guests` column while there are no plus-ones; it is the household's guest count.
- Keep: the table CHECK, `@ManyToOne` guest → household, plain `Long` invitation → household
  with a real FK, enums as VARCHAR with `@JdbcTypeCode`.

## 9. API (SMW-113)

Built on this model with no new migration. All couple endpoints need a COUPLE token (401 without
one, 403 for VENDOR / ADMIN). Another couple's household, guest or link is always 404, the same as an
unknown id. The RSVP endpoints are public: `/api/v1/rsvp/**` is in `PublicEndpoints`.

### Endpoints

| Method + path | Success | Errors |
|---|---|---|
| GET `/api/v1/couple/households` | 200, list by name, each with `guestCount` | |
| POST `/api/v1/couple/households` | 201 | 400 |
| GET `/api/v1/couple/households/{id}` | 200 | 404 |
| PUT `/api/v1/couple/households/{id}` | 200 (full replace) | 400, 404 |
| DELETE `/api/v1/couple/households/{id}` | 204 (guests and invitation go too; also deletes a friend) | 404 |
| POST `/api/v1/couple/single-guests` | 201, a friend or other guest without a family (SMW-159) | 400 |
| PUT `/api/v1/couple/single-guests/{householdId}` | 200 (full replace; FRIEND and OTHER can be swapped) | 400, 404 (also for a real household) |
| GET `/api/v1/couple/guests?search=&side=&rsvpStatus=&householdId=&page=0&size=20` | 200 `PageResponse`, by household name then guest name | 400, 404 (householdId) |
| POST `/api/v1/couple/guests` | 201 | 400, 404 (household) |
| GET `/api/v1/couple/guests/{id}` | 200 | 404 |
| PUT `/api/v1/couple/guests/{id}` | 200 (full replace; can move to another household) | 400, 404 |
| DELETE `/api/v1/couple/guests/{id}` | 204 | 404 |
| GET `/api/v1/couple/guests/summary` | 200 `{totalGuests, accepted, declined, maybe, pending, peopleComing, households, friends, others, totalChairs}` | |
| PUT `/api/v1/couple/guests/chairs` | 200 `{totalChairs}`; `null` removes it (SMW-159) | 400 (not a whole number from 1 to 5000) |
| POST `/api/v1/couple/households/{id}/rsvp-link` | 200 `{url, deadline}`; first call creates the invitation, later calls replace the token | 404 |
| GET `/api/v1/couple/households/{id}/rsvp-link` | 200 `{url, deadline}` | 404 (household, or no link yet) |
| PUT `/api/v1/couple/households/{id}/rsvp-deadline` | 200 `{url, deadline}`; `null` removes it | 400, 404 (household, or no link yet) |
| GET `/api/v1/couple/rsvps` | 200, list by household name, each `{householdId, householdName, type, hasLink, deadline, lastRespondedAt, message, guests[{id, fullName, rsvpStatus, rsvpUpdatedBy}]}` | |
| GET `/api/v1/rsvp/{token}` | 200 `{householdName, guests[{id, fullName, rsvpStatus}], message, deadline, open, brideName, groomName, weddingDate, venueName, lastRespondedAt}` | 404 |
| PUT `/api/v1/rsvp/{token}` | 200, same shape as GET | 400, 404 |

### Rules

- `search` looks in the guest's name only (since SMW-159), ignoring case. `%` and `_` are matched as text (escaped
  with `!`, because MySQL treats backslashes specially).
- Guest `rsvpStatus` is required on POST and PUT, so a PUT never resets an answer by accident. A
  real status change sets `rsvp_updated_by` (COUPLE from the guest list, GUEST through the link)
  and `rsvp_updated_at`. Sending the same status keeps the earlier values.
- `tableLabel` is only accepted with ACCEPTED. When a guest stops being ACCEPTED through the link,
  the table is cleared in the same update (`chk_guest_table`).
- Friends and others (SMW-159) are a household with `type` FRIEND or OTHER and one guest, saved together by
  `SingleGuestService`. Email and phone are on the household, so the link and RSVP work like for a family. They
  are changed only through `/couple/single-guests`: the household PUT and the guest POST, PUT and DELETE answer
  `SINGLE_GUEST_ONLY`. A household never becomes a friend, or the other way round.
- In the summary, `households` counts only type HOUSEHOLD; `friends` and `others` are separate.
- `totalChairs` is typed in by the couple and saved in `guest_settings` (one row per couple). It is null in the
  summary until then.
- `peopleComing` equals `accepted` while there are no plus-ones.
- The link is `${app.frontend-url}/rsvp/<token>`. The token is created as in section 3. A new link
  keeps the deadline and the status (DRAFT); the old link returns 404 at once.
- The RSVP page shows the couple's names, wedding date and venue (SMW-125), read through `UserService` and
  `WeddingDetailsService` for the household's couple. These and `lastRespondedAt` (the household's latest
  reply, UTC) can be null. Never the couple's email, phone or user id, and no guest phones, emails or
  tables. Guests are sorted by name, then id. `open` is false after the
  deadline (end of that day, Asia/Colombo); the page then shows the answers read-only.
- PUT `/rsvp/{token}` needs exactly one answer per guest of the household (ACCEPTED, DECLINED or
  MAYBE; PENDING is refused as a malformed body). It sets `first_responded_at` once,
  `last_responded_at` every time, and replaces `rsvp_message` (blank clears it).
- `/couple/rsvps` (SMW-127) lists every household, also without guests or a link, in three queries in total. It
  never returns the link, phones or emails. `lastRespondedAt` is only set by a reply through the link; answers
  the couple entered have `rsvpUpdatedBy` COUPLE. A replaced link keeps the reply and message.
- A household has "replied" when every guest has an answer, whoever entered it (LP, 24 Dec). The page works
  this out from `guests`, so the API has no field for it.
- A badly shaped, unknown, replaced or wrong-case token gets the same 404 "RSVP link not found".
- The token is never logged. `GlobalExceptionHandler` writes `/api/v1/rsvp/***` in its log lines;
  error bodies keep the real path (the caller already has the token).
- The invitation module reads and updates guests only through `guest/service/GuestDirectory`.

### Error codes

| Code | Status | When |
|---|---|---|
| `GUEST_TABLE_NEEDS_ACCEPTED` | 400 | `tableLabel` sent while `rsvpStatus` isn't ACCEPTED |
| `SINGLE_GUEST_ONLY` | 400 | a friend or other guest changed through the household or guest endpoints |
| `RSVP_DEADLINE_IN_PAST` | 400 | the couple sets a deadline before today (Asia/Colombo) |
| `RSVP_CLOSED` | 400 | PUT `/rsvp/{token}` after the deadline |
| `RSVP_UNKNOWN_GUEST` | 400 | an answer for a guest who isn't in this household |
| `RSVP_ANSWERS_INCOMPLETE` | 400 | not every guest answered exactly once |

404 messages (no code): "Household not found", "Guest not found", "RSVP link not found".
Validation errors are 400 with `fieldErrors`.

### Known limits

- Couples who signed up before SMW-94 have no bride and groom names, so both are null.
- No invitation emails: the couple copies the link, and `status` stays DRAFT.
- No rate limiting on `/api/v1/rsvp/**` yet (SMW-106).
- `tableLabel` is free text; table counts from the reception hall vendor come later.
- Two family members answering at the same time: the last answer wins.
- No plus-ones (Sprint 1 decision).
- The summary has no `householdsResponded`: the RSVP page counts it from `/couple/rsvps`.
