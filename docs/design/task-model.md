# Task and budget model (SMW-65)

How a couple's planning tasks, default tasks and budget will be stored. The task and budget
APIs (later tasks) and Member 2's booking module follow this.

Written by N, approved by LP on 27 Nov 2026.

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
  are plain `Long` fields too, with real FKs in SQL (`ON DELETE RESTRICT`: categories are fixed
  and packages are only soft deleted).
- A couple can have several tasks in the same category (e.g. two transport vendors), so there
  is no unique key on `(couple_user_id, vendor_category_id)`.
- In Sprint 2 the booking stores `task_id` (plain `Long` + FK to `task`), so it knows which task
  to update.
- Enums are stored as VARCHAR: `@Enumerated(EnumType.STRING)` + `@JdbcTypeCode(SqlTypes.VARCHAR)`.
- Tests: one repository test per entity with Testcontainers, like `UserRepositoryTest`.

### task_template
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| title | VARCHAR(120) | NOT NULL, e.g. "Book a reception hall" |
| vendor_category_id | BIGINT | Nullable (a task with no vendor), FK vendor_category, ON DELETE RESTRICT |
| display_order | INT | NOT NULL |

### task
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| couple_user_id | BIGINT | NOT NULL, FK users, ON DELETE CASCADE |
| title | VARCHAR(120) | NOT NULL |
| vendor_category_id | BIGINT | Nullable, which kind of vendor the task needs. FK vendor_category, ON DELETE RESTRICT |
| status | VARCHAR(20) | NOT NULL, default NO_VENDOR (see 2) |
| selected_vendor_package_id | BIGINT | Nullable, the package the couple selected. FK vendor_package, ON DELETE RESTRICT |
| selected_price | DECIMAL(12,2) | Nullable, snapshot of the package price when it's selected. Booking sets the agreed price on confirmation (Sprint 2) |
| external_vendor_name | VARCHAR(120) | Nullable, only for EXTERNAL_VENDOR (kept on COMPLETED) |
| external_vendor_contact | VARCHAR(120) | Nullable, phone or email, only for EXTERNAL_VENDOR (kept on COMPLETED) |
| external_price | DECIMAL(12,2) | Nullable, only for EXTERNAL_VENDOR (kept on COMPLETED) |
| estimated_cost | DECIMAL(12,2) | Nullable, the couple's own guess. Planning only, never deducted from the budget |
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
| COMPLETED | Done, marked by the couple |
| CANCELLED | A confirmed booking was cancelled |
| EXTERNAL_VENDOR | Couple uses a vendor from outside the platform |

`TaskStatus` is a Java enum. SMW-65 only adds the enum and the column. The moves in section 3
are built in Sprint 2.

## 3. Status transitions

The booking and payment modules don't exist yet, so this whole section is **planned for
Sprint 2**. All status changes go through one task service method (e.g.
`taskService.changeStatus(taskId, newStatus)`, exact signature in Sprint 2). It checks that the
move is in this table; any other move throws `BadRequestException` (400).

| From | To | Who / what triggers it | How (planned) |
|---|---|---|---|
| NO_VENDOR | AWAITING_VENDOR | Couple sends a booking request for a package | Booking calls the task service. Sets `selected_vendor_package_id` and the `selected_price` snapshot |
| AWAITING_VENDOR | AWAITING_PAYMENT | Vendor accepts | Booking calls the task service |
| AWAITING_VENDOR | NO_VENDOR | Vendor rejects or cancels, or the couple withdraws | Booking calls the task service. Clears the package and price |
| AWAITING_PAYMENT | NO_VENDOR | Couple or vendor cancels before the advance is paid (either side, any time) | Booking calls the task service. Clears the package and price |
| AWAITING_PAYMENT | NO_VENDOR | Booking expires (not paid in time) or another couple paid first for that date | Booking calls the task service. Clears the package and price. After an expiry the couple can only switch to EXTERNAL_VENDOR (see below) |
| AWAITING_PAYMENT | CONFIRMED | Advance paid successfully | Payment publishes `PaymentSucceededEvent`, the task module listens. Booking sets `selected_price` to the agreed price |
| CONFIRMED | CANCELLED | Couple cancels, or an admin approves the vendor's cancellation (support ticket) | Booking calls the task service. Package and price are kept for history |
| CONFIRMED | COMPLETED | Couple marks it done | Couple endpoint. No wedding-date check for now. TODO (Sprint 2): only after the wedding date from the couple profile |
| NO_VENDOR | COMPLETED | Couple marks a task done without a vendor (e.g. "Buy the rings") | Couple endpoint |
| EXTERNAL_VENDOR | COMPLETED | Couple marks it done | Couple endpoint. The external vendor details stay |
| CANCELLED | NO_VENDOR | Couple looks for a new vendor, after a couple cancel or an admin-approved vendor cancel | Couple endpoint. Clears the package and price |
| NO_VENDOR | EXTERNAL_VENDOR | Couple enters an outside vendor | Couple endpoint |
| EXTERNAL_VENDOR | NO_VENDOR | Couple removes the outside vendor | Couple endpoint. Clears the external fields |

- Other modules never use the task repository or entity (architecture rule 1). They call
  `TaskService` or publish an event.
- Booking and task are both MySQL, so booking's direct service call runs in the booking's
  transaction. Booking stores `task_id` to know which task to update.
- Payment uses an event: the task listener has `@TransactionalEventListener(phase = AFTER_COMMIT)`,
  so the task only changes once the payment is really saved. It needs its own transaction
  (`REQUIRES_NEW`) because the payment's transaction has already committed.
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
| Spent | Not stored | Service: `selected_price` of every task with a package except CANCELLED, plus `external_price` of every task with an external vendor (`external_vendor_name` set: EXTERNAL_VENDOR or COMPLETED) |
| Estimated cost | `task.estimated_cost` | Planning only, never deducted |
| Remaining | Not stored | Service: total − spent. Can go below 0, the UI shows "over budget" |

Remaining is calculated on every request, not stored. A stored number would have to be updated
on every booking, cancellation and budget change, and one missed update leaves it wrong.

`selected_price` is a snapshot, so the budget never needs the vendor module, and a vendor
editing a package later doesn't change the couple's budget.

External prices still count after the task is COMPLETED, like marketplace prices count until
CANCELLED. Otherwise completing an external task would drop its cost from the budget.

## 5. Default tasks

`task_template` is filled by a Flyway seed:
- 16 vendor tasks, one per category, e.g. "Book a reception hall". `display_order` 1–16
  follows the categories. The seed finds each category by its `code` (like the SMW-60 category
  seed), so no ids are hard-coded.
- 7 tasks without a vendor (`vendor_category_id` NULL), `display_order` 17–23: "Prepare the
  guest list", "Choose the wedding outfits", "Buy the rings", "Send invitations", "Plan the
  table seating", "Register the marriage", "Plan the honeymoon".

Rules:
- Copying the templates into a new couple's `task` rows (`is_default = TRUE`) happens at couple
  registration. That hook is a later task, not SMW-65.
- Couples can add their own tasks (`is_default = FALSE`).
- Couples can delete any task, defaults included, except tasks in AWAITING_PAYMENT or CONFIRMED.
  Those must be cancelled first (400 otherwise). Checked in the service (Sprint 2).

## 6. Indexes and DB checks

Indexes:
- `idx_task_couple_order (couple_user_id, display_order)`: the couple's task list, also serves
  the FK.
- `uk_couple_budget_couple (couple_user_id)`: one budget per couple, also serves the FK.
- `idx_task_category (vendor_category_id)` and `idx_task_package (selected_vendor_package_id)`:
  named indexes for the vendor FKs (MySQL would add unnamed ones anyway).

DB checks:
- `chk_task_selected_price`: `selected_price IS NULL OR selected_price >= 0`.
- `chk_task_estimated_cost`: `estimated_cost IS NULL OR estimated_cost >= 0`.
- `chk_task_external_price`: `external_price IS NULL OR external_price >= 0`.
- `chk_task_external`: EXTERNAL_VENDOR needs `external_vendor_name`; COMPLETED may keep the
  external fields (null or set); any other status has all three external fields NULL.
  `(status = 'EXTERNAL_VENDOR' AND external_vendor_name IS NOT NULL) OR status = 'COMPLETED'`
  `OR (status NOT IN ('EXTERNAL_VENDOR', 'COMPLETED') AND external_vendor_name IS NULL AND`
  `external_vendor_contact IS NULL AND external_price IS NULL)`.
- `chk_couple_budget_total`: `total_budget >= 0`.

No check uses an FK column, so ON DELETE CASCADE on `couple_user_id` is allowed (MySQL forbids
ON DELETE on columns used in a CHECK).

| FK | ON DELETE | Why |
|---|---|---|
| task.couple_user_id → users | CASCADE | Tasks only make sense with their couple |
| couple_budget.couple_user_id → users | CASCADE | Same |
| task.vendor_category_id, task_template.vendor_category_id → vendor_category | RESTRICT | Categories are fixed |
| task.selected_vendor_package_id → vendor_package | RESTRICT | Packages are only soft deleted |

## 7. Migrations

Timestamps are the real time when each file is written, later than every existing file
(newest today: `V202611271138__vendor_seed_categories.sql`).

1. `V<yyyyMMddHHmm>__task_create_and_seed_task_template.sql`
2. `V<yyyyMMddHHmm>__task_create_task_and_couple_budget_tables.sql`

## 8. Open questions (Sprint 2)

- A couple may delete an AWAITING_VENDOR task, but the booking will point to it with `task_id`.
  What should `booking.task_id` do then: ON DELETE CASCADE, or should the task service cancel the
  booking request first? To agree with Member 2.

## 9. Decisions (LP, 27 Nov)

- Real FKs from `task.vendor_category_id` and `task_template.vendor_category_id` to
  `vendor_category`, and from `task.selected_vendor_package_id` to `vendor_package`. Plain `Long`
  in Java, ON DELETE RESTRICT. The seed finds categories by `code`.
- `task.selected_price` (nullable, >= 0) is a snapshot set when the couple selects a package.
  Booking updates it to the agreed price on confirmation (Sprint 2).
- Remaining budget = `total_budget` − `selected_price` of every task with a package except
  CANCELLED − `external_price` of every task with an external vendor. `estimated_cost` is
  planning only. Calculated, not stored.
- External vendor on COMPLETED tasks (confirmed by LP, 27 Nov): `external_price` counts for
  every task with an external vendor (EXTERNAL_VENDOR or COMPLETED), like marketplace prices
  count until CANCELLED. `chk_task_external` keeps the external vendor details on COMPLETED tasks.
- Wedding date goes on a couple profile in LP's user module (backlog), not SMW-65. The task model
  doesn't depend on it.
- The couple sets COMPLETED: CONFIRMED → COMPLETED (no wedding-date check yet, TODO for Sprint 2),
  NO_VENDOR → COMPLETED and EXTERNAL_VENDOR → COMPLETED.
- All status changes go through one `TaskService` method. Booking stores `task_id` (Long + FK)
  and calls it in Sprint 2.
- A couple can have several tasks in the same category. No unique constraint.
- Templates: the 16 vendor tasks plus tasks without a vendor. Couples can delete any task except
  AWAITING_PAYMENT or CONFIRMED ones (cancel first).
- CANCELLED → NO_VENDOR is allowed after a couple cancel and after an admin-approved vendor cancel.
- Before payment either side can cancel at any time (AWAITING_VENDOR / AWAITING_PAYMENT → NO_VENDOR).
- After an unpaid expiry (14 days before the wedding) only EXTERNAL_VENDOR is possible for that
  task, except after an admin-approved vendor cancellation. The date rule lives in booking.
