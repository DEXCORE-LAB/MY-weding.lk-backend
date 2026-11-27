# Task and budget model (SMW-65)

How a couple's planning tasks, default tasks and budget will be stored. The task and budget
APIs (later tasks) and Member 2's booking module follow this.

Written by N. Status: draft, waiting for LP review.

## 1. Tables

All tables are in MySQL, module `modules/task`. Entities extend `BaseEntity` (`id BIGINT` auto
increment + `created_at`, `updated_at`). Money is `DECIMAL(12,2)` in LKR (`BigDecimal` in Java).

| Table | Purpose |
|---|---|
| task_template | Fixed list of default tasks (seed data) |
| task | One planning task of a couple, e.g. "Book a photographer" |
| couple_budget | The couple's total budget, one row per couple |

```mermaid
erDiagram
    users ||--o{ task : "couple has"
    users ||--o| couple_budget : has
    vendor_category |o--o{ task_template : for
    vendor_category |o--o{ task : for
    vendor_package |o--o{ task : "selected in"
```

- The couple is a `users` row with role COUPLE. In Java `couple_user_id` is a plain `Long
  coupleUserId`, never the `User` entity. The FK to `users(id)` is still in the database.
- `vendor_category_id` and `selected_vendor_package_id` point into the vendor module, so they
  are plain `Long` fields too. Whether they get real FKs is open question 1.
- Enums are stored as VARCHAR: `@Enumerated(EnumType.STRING)` + `@JdbcTypeCode(SqlTypes.VARCHAR)`.
- Tests: one repository test per entity with Testcontainers, like `UserRepositoryTest`.

### task_template
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| title | VARCHAR(120) | NOT NULL, e.g. "Book a reception hall" |
| vendor_category_id | BIGINT | Nullable (a task with no vendor), vendor category |
| display_order | INT | NOT NULL |

### task
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| couple_user_id | BIGINT | NOT NULL, FK users, ON DELETE CASCADE |
| title | VARCHAR(120) | NOT NULL |
| vendor_category_id | BIGINT | Nullable, which kind of vendor the task needs |
| status | VARCHAR(20) | NOT NULL, default NO_VENDOR (see 2) |
| selected_vendor_package_id | BIGINT | Nullable, the package the couple booked |
| external_vendor_name | VARCHAR(120) | Nullable, only for EXTERNAL_VENDOR |
| external_vendor_contact | VARCHAR(120) | Nullable, phone or email, only for EXTERNAL_VENDOR |
| external_price | DECIMAL(12,2) | Nullable, only for EXTERNAL_VENDOR |
| estimated_cost | DECIMAL(12,2) | Nullable, the couple's own guess |
| due_date | DATE | Nullable, set by the couple. Not linked to the wedding date |
| display_order | INT | NOT NULL, default 0 |
| is_default | BOOLEAN | NOT NULL, default FALSE. TRUE when copied from a template |

The payment status is NOT on the task. It belongs to the payment module (Member 3, later).

### couple_budget
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| couple_user_id | BIGINT | NOT NULL, unique, FK users, ON DELETE CASCADE |
| total_budget | DECIMAL(12,2) | NOT NULL |

No row means the couple hasn't set a budget yet.

## 2. Task status

| Status | Meaning |
|---|---|
| NO_VENDOR | No vendor chosen yet (start) |
| AWAITING_VENDOR | Couple sent a booking request, waiting for the vendor |
| AWAITING_PAYMENT | Vendor accepted, the advance is not paid yet |
| CONFIRMED | Advance paid, the booking is confirmed |
| COMPLETED | Done |
| CANCELLED | A confirmed booking was cancelled |
| EXTERNAL_VENDOR | Couple uses a vendor from outside the platform |

`TaskStatus` is a Java enum. The allowed moves below live in the task service. A move that
isn't in the table throws `BadRequestException` (400).

## 3. Status transitions

The booking module doesn't exist yet, so the booking and payment rows are **planned** method
and event names, to be agreed with Member 2.

| From | To | Who / what triggers it | How (planned) |
|---|---|---|---|
| NO_VENDOR | AWAITING_VENDOR | Couple sends a booking request for a package | Booking service calls `taskService.markAwaitingVendor(taskId, packageId)`. Sets `selected_vendor_package_id` |
| AWAITING_VENDOR | AWAITING_PAYMENT | Vendor accepts | Booking service calls `taskService.markAwaitingPayment(taskId)` |
| AWAITING_VENDOR | NO_VENDOR | Vendor rejects or cancels, or the couple withdraws | Booking service calls `taskService.resetToNoVendor(taskId)`. Clears the package |
| AWAITING_PAYMENT | NO_VENDOR | Couple or vendor cancels before the advance is paid (either side, any time) | Proposed: booking service calls `taskService.resetToNoVendor(taskId)`, like the row above. No payment is involved, and `BookingCancelledEvent` stays for confirmed bookings only. Clears the package |
| AWAITING_PAYMENT | NO_VENDOR | Booking expires (not paid in time) or another couple paid first for that date | Booking publishes `BookingExpiredEvent`, task listens. After an expiry the couple can only switch to EXTERNAL_VENDOR (see below) |
| AWAITING_PAYMENT | CONFIRMED | Advance paid successfully | Payment publishes `PaymentSucceededEvent`, task listens |
| CONFIRMED | CANCELLED | Couple cancels, or the vendor cancels through a support ticket | Booking publishes `BookingCancelledEvent`, task listens |
| CONFIRMED | COMPLETED | After the wedding | Open question 5 |
| CANCELLED | NO_VENDOR | Couple looks for a new vendor (proposed) | Task service, couple endpoint |
| NO_VENDOR | EXTERNAL_VENDOR | Couple enters an outside vendor | Task service, couple endpoint |
| EXTERNAL_VENDOR | NO_VENDOR | Couple removes the outside vendor | Task service. Clears the external fields |

- Other modules never use the task repository or entity (architecture rule 1). They call
  `TaskService` or publish an event.
- Booking and task are both MySQL, so a direct service call runs in the booking's transaction.
- Event listeners use `@TransactionalEventListener(phase = AFTER_COMMIT)`, so the task only
  changes once the payment or booking is really saved. They need their own transaction
  (`REQUIRES_NEW`) because the first one has already committed.
- Wedding-date rules (expiry 14 days before the wedding, advance only 30 to 14 days before)
  are handled by booking and payment later. The task only receives the resulting status change.
- After a booking expires unpaid (14 days before the wedding), the couple can't book another
  marketplace vendor for that task. The booking module refuses new marketplace requests in the
  last 14 days, so the couple can only switch to EXTERNAL_VENDOR. Exception: if an admin approves
  a vendor's cancellation (support ticket), the couple may book another vendor even inside the
  last 2 weeks. The task status itself stays NO_VENDOR; the date rule lives in booking.

## 4. Budget

| Rule | How it's stored | How it's checked |
|---|---|---|
| Total budget | `couple_budget.total_budget` | Set by the couple, `>= 0` |
| Spent | Not stored | Service: sum of the selected package prices of the couple's tasks (open questions 2 and 3) |
| Remaining | Not stored | Service: total − spent. Can go below 0, the UI shows "over budget" |

Remaining is calculated on every request, not stored. A stored number would have to be updated
on every booking, cancellation and budget change, and one missed update leaves it wrong.

Package prices live in the vendor module, so without a price snapshot (open question 2) the
task service asks a vendor service for them. It never reads `vendor_package` directly.

## 5. Default tasks

- `task_template` is filled by a Flyway seed: one task per vendor category (16), e.g. "Book a
  reception hall", with `display_order` following the categories.
- The seed finds each category by its `code` (like the SMW-60 category seed), so no ids are
  hard-coded.
- Copying the templates into a new couple's `task` rows (`is_default = TRUE`) happens at couple
  registration. That hook is a later task, not SMW-65.
- Couples can add their own tasks (`is_default = FALSE`).

## 6. Indexes and DB checks

Indexes:
- `idx_task_couple_order (couple_user_id, display_order)`: the couple's task list, also serves
  the FK.
- `uk_couple_budget_couple (couple_user_id)`: one budget per couple, also serves the FK.

DB checks:
- `chk_task_estimated_cost`: `estimated_cost IS NULL OR estimated_cost >= 0`.
- `chk_task_external_price`: `external_price IS NULL OR external_price >= 0`.
- `chk_task_external`: `(status = 'EXTERNAL_VENDOR' AND external_vendor_name IS NOT NULL)`
  `OR (status <> 'EXTERNAL_VENDOR' AND external_vendor_name IS NULL AND external_vendor_contact
  IS NULL AND external_price IS NULL)`.
- `chk_couple_budget_total`: `total_budget >= 0`.

No check uses an FK column, so ON DELETE CASCADE on `couple_user_id` is allowed (MySQL forbids
ON DELETE on columns used in a CHECK).

| FK | ON DELETE | Why |
|---|---|---|
| task.couple_user_id → users | CASCADE | Tasks only make sense with their couple |
| couple_budget.couple_user_id → users | CASCADE | Same |
| vendor_category / vendor_package (if FKs) | none | Categories are fixed, packages are soft deleted |

## 7. Migrations

Timestamps are the real time when each file is written, later than every existing file
(newest today: `V202611271138__vendor_seed_categories.sql`).

1. `V<yyyyMMddHHmm>__task_create_and_seed_task_template.sql`
2. `V<yyyyMMddHHmm>__task_create_task_and_couple_budget_tables.sql`

## 8. Open questions

1. Now that SMW-59 is merged, should `task.vendor_category_id`, `task_template.vendor_category_id`
   and `task.selected_vendor_package_id` get real FKs to `vendor_category` / `vendor_package`?
   Is a seed that looks categories up by `code` ok?
2. Packages can be edited (until locked). Should the task store the package price at selection
   time (`selected_package_price`, a snapshot) for the budget? It would also save a call to
   the vendor module.
3. Does an external vendor's price count against the budget? Does `estimated_cost` count for
   tasks without a vendor? Which statuses count as spent (e.g. AWAITING_VENDOR or only
   AWAITING_PAYMENT and later)?
4. Wedding date: not stored anywhere yet. Member 3 thinks it belongs on the couple's profile in
   the user module (LP). The task model doesn't depend on it.
5. Who sets COMPLETED, and when: the couple, or automatically after the wedding / payment release?
   Tasks without a vendor (e.g. "Buy the rings") and EXTERNAL_VENDOR tasks also need to be marked
   done; should the couple be able to move NO_VENDOR → COMPLETED and EXTERNAL_VENDOR → COMPLETED?
6. How does booking know which task to update: does the booking store `task_id`? Can a couple
   have two tasks of the same category (e.g. two transport vendors)?
7. Templates: only the 16 vendor tasks, or also tasks without a vendor? Can couples delete
   default tasks?
8. Is CANCELLED → NO_VENDOR (look for a new vendor) ok?
