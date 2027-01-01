# Task and budget model (SMW-65, SMW-107)

How a couple's planning tasks, default tasks, budget, budget categories and expenses are stored.
The task and budget API (SMW-107) and Member 2's booking module follow this.

Written by N, approved by LP on 27 Nov 2026 (SMW-65). Budget categories, expenses and lazy defaults
added for SMW-107, approved by LP on 13 Dec 2026. Package selection for booking (section 3) approved
by LP on 15 Dec 2026.

## 1. Tables

All tables are in MySQL, module `modules/task`. Entities extend `BaseEntity` (`id BIGINT` auto
increment + `created_at`, `updated_at`). Money is `DECIMAL(12,2)` in LKR (`BigDecimal` in Java).
No money value can be negative.

| Table | Purpose |
|---|---|
| task_template | Fixed list of default tasks (seed data) |
| task | One planning task of a couple, e.g. "Book a photographer" |
| couple_budget | The couple's total budget, one row per couple |
| budget_category_template | Fixed list of default budget categories (seed data, SMW-107) |
| budget_category | One budget category of a couple with a planned amount (SMW-107) |
| expense | Money a couple spent, under one of their budget categories (SMW-107) |
| couple_planning_setup | Marker: the couple's defaults were created (SMW-107) |

```mermaid
erDiagram
    users ||--o{ task : "couple has"
    users ||--o| couple_budget : has
    users ||--o{ budget_category : has
    users ||--o{ expense : has
    users ||--o| couple_planning_setup : has
    vendor_category |o--o{ task_template : for
    vendor_category |o--o{ task : for
    vendor_package |o--o{ task : "selected in"
    budget_category_template |o--o{ task_template : "default category"
    budget_category |o--o{ task : "counted in"
    budget_category ||--o{ expense : "spent in"
```

- The couple is a `users` row with role COUPLE. In Java `couple_user_id` is a plain `Long
  coupleUserId`, never the `User` entity. The FK to `users(id)` is still in the database.
- `vendor_category_id` and `selected_vendor_package_id` point into the vendor module, so they
  are plain `Long` fields too, with real FKs in SQL (`ON DELETE RESTRICT`: categories are fixed
  and packages are only soft deleted).
- Links between task module tables (`task.budget_category_id`, `expense.budget_category_id`) are
  plain `Long` fields as well, to keep one style.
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
| budget_category_code | VARCHAR(40) | Nullable (a task with no cost), FK budget_category_template(code). SMW-107 |
| display_order | INT | NOT NULL |

### task
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| couple_user_id | BIGINT | NOT NULL, FK users, ON DELETE CASCADE |
| title | VARCHAR(120) | NOT NULL |
| vendor_category_id | BIGINT | Nullable, which kind of vendor the task needs. FK vendor_category, ON DELETE RESTRICT |
| budget_category_id | BIGINT | Nullable, the couple's budget category its price counts in. FK budget_category, ON DELETE SET NULL. SMW-107 |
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

### budget_category_template (SMW-107)
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| code | VARCHAR(40) | NOT NULL, unique, e.g. `VENUE`. Seeds and templates refer to it |
| name | VARCHAR(60) | NOT NULL, e.g. "Venue & reception" |
| display_order | INT | NOT NULL |

### budget_category (SMW-107)
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| couple_user_id | BIGINT | NOT NULL, FK users, ON DELETE CASCADE |
| name | VARCHAR(60) | NOT NULL, unique per couple (see below) |
| planned_amount | DECIMAL(12,2) | NOT NULL, default 0 |
| display_order | INT | NOT NULL, default 0 |

Copied from the templates (see 5), then the couple can rename, add and delete categories.

Names are unique per couple, ignoring upper/lower case and spaces at the ends:
- The service trims the name and checks first, so the API gives a clean 409
  `BUDGET_CATEGORY_NAME_TAKEN` (`DuplicateResourceException` with a code, like the vendor module).
- The database backs it up with `uk_budget_category_couple_name (couple_user_id, name)`. The table
  uses `utf8mb4_0900_ai_ci`, which ignores case, so "Venue" and "venue" clash. That collation does
  count trailing spaces, which is why the service trims.

### expense (SMW-107)
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| couple_user_id | BIGINT | NOT NULL, FK users, ON DELETE CASCADE |
| budget_category_id | BIGINT | NOT NULL, FK budget_category, ON DELETE CASCADE (see 6) |
| title | VARCHAR(120) | NOT NULL |
| amount | DECIMAL(12,2) | NOT NULL, more than 0 |
| paid_on | DATE | Nullable |
| note | VARCHAR(500) | Nullable. Never logged |

Expenses are only for costs that aren't on a vendor task (e.g. poruwa items, homecoming
clothes). A vendor's price is already counted through its task, so recording it again as an
expense would count it twice. The UI says this (SMW-108).

### couple_planning_setup (SMW-107)
| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| couple_user_id | BIGINT | NOT NULL, unique, FK users, ON DELETE CASCADE |

One row means the couple's default tasks and budget categories were created (see 5).

## 2. Task status

| Status | Meaning | Set by |
|---|---|---|
| NO_VENDOR | No vendor chosen yet (start) | Couple or booking |
| AWAITING_VENDOR | Couple sent a booking request, waiting for the vendor | Booking only |
| AWAITING_PAYMENT | Vendor accepted, the advance is not paid yet | Booking only |
| CONFIRMED | Advance paid, the booking is confirmed | Payment only |
| COMPLETED | Done, marked by the couple | Couple |
| CANCELLED | A confirmed booking was cancelled | Booking only |
| EXTERNAL_VENDOR | Couple uses a vendor from outside the platform | Couple |

AWAITING_VENDOR, AWAITING_PAYMENT, CONFIRMED and CANCELLED are reserved for the booking flow:
the couple's status endpoint never accepts them as the new status (400).

`TaskStatus` is a Java enum. The enum needs no change for SMW-107.

## 3. Status transitions

All status changes go through one task service method (`TaskService.changeStatus`). It checks
that the move is in this table; any other move throws `BadRequestException` (400).

**Couple moves (SMW-107, built now)** via `PATCH /api/v1/couple/tasks/{id}/status`:

| From | To | Rule |
|---|---|---|
| NO_VENDOR | EXTERNAL_VENDOR | Couple enters an outside vendor. Name required, contact and price optional |
| EXTERNAL_VENDOR | EXTERNAL_VENDOR | Couple edits the outside vendor's details |
| EXTERNAL_VENDOR | NO_VENDOR | Couple removes the outside vendor. Clears the external fields |
| NO_VENDOR | COMPLETED | Couple marks a task done without a vendor (e.g. "Buy the rings") |
| EXTERNAL_VENDOR | COMPLETED | Couple marks it done. The external vendor details stay |
| CONFIRMED | COMPLETED | Couple marks it done. Allowed with the active package (package and price kept). No wedding-date check for now. TODO (Sprint 3 booking design): completion allowed only on or after the wedding date, because it counts towards a "successful booking" for early fund release |
| COMPLETED | NO_VENDOR | Undo, only for tasks without a marketplace package (`selected_vendor_package_id` NULL). Clears the external fields |
| COMPLETED | EXTERNAL_VENDOR | Undo, only for tasks without a marketplace package. Name required (the kept details can be sent again) |
| CANCELLED | NO_VENDOR | Couple looks for a new vendor, after a couple cancel or an admin-approved vendor cancel. Clears the package and price |

Tasks with a marketplace package can't undo COMPLETED; they get their own rules with the booking
flow.

How the couple's status endpoint applies this (SMW-107 step 5, rules in `TaskStatusRules`):
- Any move not in the table above → 400 `TASK_STATUS_CHANGE_NOT_ALLOWED`. That includes the booking
  statuses as a target, the same status again (only EXTERNAL_VENDOR → EXTERNAL_VENDOR is allowed, as
  the edit), and CANCELLED → EXTERNAL_VENDOR (go to NO_VENDOR first, then EXTERNAL_VENDOR).
- A task with an active package (package set, status not CANCELLED) only allows CONFIRMED →
  COMPLETED. Undo of COMPLETED needs no package at all.
- Moving to EXTERNAL_VENDOR: name required (trimmed, not blank) → else 400
  `EXTERNAL_VENDOR_NAME_REQUIRED`. Contact and price are optional; all three are replaced by the
  body (a field left out is cleared). Name and contact up to 120 characters, price >= 0 with 2
  decimals.
- External fields sent with any other target → 400 `EXTERNAL_VENDOR_FIELDS_NOT_ALLOWED`. Unknown
  JSON fields are ignored.
- External fields are cleared when moving to NO_VENDOR, kept on EXTERNAL_VENDOR → COMPLETED. So
  `external_price` counts (name set) on EXTERNAL_VENDOR and on COMPLETED tasks that had one, and
  stops counting after an undo.

**Booking and payment moves (planned for Sprint 2, not built in SMW-107):**

| From | To | Who / what triggers it | How (planned) |
|---|---|---|---|
| NO_VENDOR | AWAITING_VENDOR | Couple sends a booking request for a package | Booking calls `selectPackageForBooking` (sets `selected_vendor_package_id` and the `selected_price` snapshot, see below), then sets the status in the same transaction |
| AWAITING_VENDOR | AWAITING_PAYMENT | Vendor accepts | Booking calls the task service |
| AWAITING_VENDOR | NO_VENDOR | Vendor rejects or cancels, or the couple withdraws | Booking calls the task service. Clears the package and price |
| AWAITING_PAYMENT | NO_VENDOR | Couple or vendor cancels before the advance is paid (either side, any time) | Booking calls the task service. Clears the package and price |
| AWAITING_PAYMENT | NO_VENDOR | Booking expires (not paid in time) or another couple paid first for that date | Booking calls the task service. Clears the package and price. After an expiry the couple can only switch to EXTERNAL_VENDOR (see below) |
| AWAITING_PAYMENT | CONFIRMED | Advance paid successfully | Payment publishes `PaymentSucceededEvent`, the task module listens. Booking sets `selected_price` to the agreed price |
| CONFIRMED | CANCELLED | Couple cancels, or an admin approves the vendor's cancellation (support ticket) | Booking calls the task service. Package and price stay on the task until the couple moves it back to NO_VENDOR. The booking history lives in the booking module, not on the task |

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

### Package selection for booking (SMW-107 follow-up)

Choosing a package IS the booking request, so there is no endpoint for it in the task module. The
booking flow (Sprint 3) calls one service method:

`TaskService.selectPackageForBooking(coupleUserId, taskId, packageId)`
- Checks the rules below (`TaskPackageValidator`), then saves `selected_vendor_package_id` and
  `selected_price`.
- Does NOT change the status. Booking sets AWAITING_VENDOR itself, in the same transaction. If
  either part fails, both are rolled back.
- `coupleUserId` is the logged-in couple, passed on by booking, never an id from a request.
- The price always comes from the vendor module's lookup, never from the caller.

Packages are read only through the vendor module's `PackageLookup.findForTask(packageId,
coupleUserId)`. The checks run in this order, and the first one that fails is the answer:

| # | Check | If it fails | Message |
|---|---|---|---|
| 1 | The task exists and belongs to the couple | 404, no code | Task not found |
| 2 | The task is NO_VENDOR | 400 `TASK_PACKAGE_CHANGE_NOT_ALLOWED` | The package can't be changed at this stage |
| 3 | The lookup finds the package | 404, no code | Package not found |
| 4 | It's published, not deleted, and its vendor is approved | 400 `PACKAGE_NOT_AVAILABLE` | This package isn't available |
| 5 | The task has a vendor category | 400 `PACKAGE_CATEGORY_MISMATCH` | Choose a vendor category for this task first |
| 6 | The package's vendor category is the task's | 400 `PACKAGE_CATEGORY_MISMATCH` | This package is for a different vendor category |

- The lookup finds nothing for an unknown id and for a private package made for another couple.
  Both give the same 404, and the message never says "private".
- A deleted package can still be marked published, so the three flags in check 4 are checked
  separately.
- The task stores the category's id and the lookup returns its code. They are matched through
  `VendorQueryService.listCategories()`, which lists active categories only, so a task whose
  category was switched off is refused too (check 6).
- A missing vendor category is never filled in from the package.
- If any check fails, the task keeps the package and price it had.

The price snapshot:
- It counts in the budget as soon as the package is selected.
- It stays the same when the vendor changes the price later. It's only replaced when a package is
  selected again, or when booking sets the agreed price.
- A selected package that later becomes unpublished or deleted, or whose vendor loses approval,
  changes nothing on the task. The selection and its price stay.

## 4. Budget

| Value | How it's stored | How it's worked out |
|---|---|---|
| Total budget | `couple_budget.total_budget` | Set by the couple, `>= 0` |
| Planned per category | `budget_category.planned_amount` | Set by the couple, `>= 0`. The sum MAY be more than the total budget |
| Spent | Not stored | Sum of the couple's `expense.amount` |
| Package commitments | Not stored | `selected_price` of every task with a package except CANCELLED (a cancelled task's price never counts) |
| External vendor commitments | Not stored | `external_price` of every task with an external vendor (`external_vendor_name` set: EXTERNAL_VENDOR or COMPLETED) |
| Remaining | Not stored | total − spent − package commitments − external vendor commitments. Can go below 0 |
| Unallocated | Not stored | total − sum of planned amounts. Can go below 0 (not blocked) |
| Over budget | Not stored | remaining < 0 |
| Over allocated | Not stored | unallocated < 0 (LP, 10.17). The UI shows a warning |
| Planned total | Not stored | Sum of planned amounts |
| Estimated cost | `task.estimated_cost` | Planning only, never deducted |

Per category the summary shows: planned, spent (its expenses), committed (package and external
prices of the tasks in that category) and remaining (planned − spent − committed). Prices of
tasks without a budget category are shown as `uncategorisedCommitted`.

If the couple hasn't set a total budget yet, total, remaining and unallocated are `null` and over
budget and over allocated are `false`; spent, commitments, planned total and every per-category
figure are still shown.

### Summary endpoint (SMW-107 step 8)
`GET /api/v1/couple/budget/summary`:
```json
{"totalBudget": 3000000.00, "spent": 120000.00, "packageCommitments": 150000.00,
 "externalVendorCommitments": 40000.00, "commitments": 190000.00, "remaining": 2690000.00,
 "plannedTotal": 3200000.00, "unallocated": -200000.00, "overBudget": false, "overAllocated": true,
 "uncategorisedCommitted": 0.00,
 "categories": [{"id": 41, "name": "Venue & reception", "planned": 1500000.00, "spent": 50000.00,
                 "committed": 0.00, "remaining": 1450000.00}]}
```
- Money always has 2 decimals; an empty sum is `0.00`, never null (only the three total-based
  values are null when no total is set).
- Categories in the same order as the categories list, every category listed.
- All reads run in one read-only transaction, so the numbers come from the same snapshot. 5 queries
  (budget, categories, and expenses, package prices and external prices grouped by category); the
  totals are added up from the grouped rows, so they always equal the sum of their parts.

Everything is calculated on every request, not stored. A stored number would have to be updated
on every booking, cancellation, expense and budget change, and one missed update leaves it wrong.

`selected_price` is a snapshot, so the budget never needs the vendor module, and a vendor
editing a package later doesn't change the couple's budget.

External prices still count after the task is COMPLETED, like marketplace prices count until
CANCELLED. Otherwise completing an external task would drop its cost from the budget.

### Budget endpoints (SMW-107 step 6)
- `GET /api/v1/couple/budget` → `{totalBudget}`, `null` while it isn't set.
- `PUT /api/v1/couple/budget` `{totalBudget}` (required, `>= 0`, 2 decimals) creates the row or
  updates it. Once set it can't go back to "not set" (LP, 10.14).
- Two PUTs at once for a new couple: both try to insert, the unique key `uk_couple_budget_couple`
  lets one win, and the other reads the winner's row and updates it. Both get 200, there's still
  one row, the last write wins. To make that retry possible, setting the total runs without one
  big transaction (each repository call has its own, like `ensureDefaults`).
- `GET /api/v1/couple/budget/categories` (by display order, then id), `POST` (201), `PUT /{id}`,
  `DELETE /{id}` (204). Name: required, max 60 as sent, trimmed before saving. `plannedAmount`:
  `>= 0`, 2 decimals, 0 when left out on POST, required on PUT. `displayOrder` left out: at the
  end on POST, unchanged on PUT. Response: `id, name, plannedAmount, displayOrder` (LP, 10.15).

### Expense endpoints (SMW-107 step 7)
- `GET /api/v1/couple/budget/expenses?categoryId=&page=0&size=20` → `PageResponse` (size 1–50).
  Order: `paid_on DESC, id DESC` (MySQL puts undated expenses last; the newest added first within
  a day). A `categoryId` of another couple, or unknown, gives 404 (not an empty page).
- `GET /{id}`, `POST` (201), `PUT /{id}` (full replace: `paidOn` / `note` left out are cleared; the
  category may change to another of the couple's own), `DELETE /{id}` (204). Another couple's
  expense: 404.
- Body: `budgetCategoryId` (required, the couple's own, else 404), `title` (required, max 120,
  trimmed), `amount` (> 0, 2 decimals), `paidOn` (optional, future dates allowed, LP 10.16), `note`
  (optional, max 500, trimmed, blank = null). Response: `id, budgetCategoryId, title, amount,
  paidOn, note`.
- POST/PUT read the target category with a shared row lock (`FOR SHARE`). An expense racing a
  category delete waits, then finds no category: 404 "Budget category not found". If the expense
  locks first, the delete waits and then sees it (400 `CATEGORY_HAS_EXPENSES`). A foreign key error
  on `fk_expense_category` is also turned into that 404, as a safety net.

## 5. Default tasks and budget categories

### Categories (`budget_category_template`, 13)
| Order | Code | Name |
|---|---|---|
| 1 | VENUE | Venue & reception |
| 2 | CEREMONY | Poruwa ceremony & astrology |
| 3 | PHOTO_VIDEO | Photography & video |
| 4 | FOOD | Catering & cake |
| 5 | ATTIRE | Bridal dressing & attire |
| 6 | DECOR | Decoration & flowers |
| 7 | ENTERTAINMENT | Music & dancing |
| 8 | STATIONERY | Invitations |
| 9 | TRANSPORT | Transport |
| 10 | JEWELLERY | Jewellery & rings |
| 11 | HOMECOMING | Homecoming |
| 12 | HONEYMOON | Honeymoon |
| 13 | OTHER | Other |

### Tasks (`task_template`, 25) and their category
| Order | Title | Vendor category | Budget category |
|---|---|---|---|
| 1 | Book a reception hall | RECEPTION_HALL | VENUE |
| 2 | Book a photographer | PHOTOGRAPHER | PHOTO_VIDEO |
| 3 | Book a videographer | VIDEOGRAPHER | PHOTO_VIDEO |
| 4 | Book a decorator | DECORATOR | DECOR |
| 5 | Book a florist | FLORIST | DECOR |
| 6 | Book a caterer | CATERER | FOOD |
| 7 | Book bridal dressing | BRIDAL_DRESSING | ATTIRE |
| 8 | Book groom wear | GROOM_WEAR | ATTIRE |
| 9 | Order the wedding cake | WEDDING_CAKE | FOOD |
| 10 | Book music, DJ or a band | MUSIC_DJ_BAND | ENTERTAINMENT |
| 11 | Book a dancing troupe | DANCING_TROUPE | ENTERTAINMENT |
| 12 | Book wedding transport | TRANSPORT | TRANSPORT |
| 13 | Order invitation cards | INVITATION_CARDS | STATIONERY |
| 14 | Book the poruwa ceremony | PORUWA_CEREMONY | CEREMONY |
| 15 | Choose bridal jewellery | JEWELLERY | JEWELLERY |
| 16 | Consult a wedding astrologer | WEDDING_ASTROLOGER | CEREMONY |
| 17 | Prepare the guest list | – | – (no cost) |
| 18 | Choose the wedding outfits | – | ATTIRE |
| 19 | Buy the rings | – | JEWELLERY |
| 20 | Send invitations | – | STATIONERY |
| 21 | Plan the table seating | – | – (no cost) |
| 22 | Register the marriage | – | OTHER |
| 23 | Plan the honeymoon | – | HONEYMOON |
| 24 | Plan the homecoming | – | HOMECOMING |
| 25 | Order wedding cake boxes for guests | – | FOOD |

Templates 1–23 come from the SMW-65 seed; SMW-107 adds the budget category codes and templates
24–25. Seeds find vendor categories and budget categories by `code`, so no ids are hard-coded.

### When they are created (lazy, SMW-107)
- Defaults are created the first time the couple uses their tasks or budget, NOT at
  registration (registration code is not touched). Every couple task/budget endpoint calls
  `ensureDefaults(coupleId)` first. It's one indexed lookup of the marker, and running it before
  writes too means a category the couple adds first can't clash with a default name later.
- `ensureDefaults` is called from the CONTROLLER, before any `@Transactional` service method,
  never from inside one. It's `@Transactional(propagation = NEVER)`, so Spring refuses to run it
  inside a transaction. Inside one, a duplicate marker would mark the caller's transaction
  rollback-only, and under MySQL REPEATABLE READ the caller's snapshot could miss the new rows
  (the first list would come back empty).
- If there's no `couple_planning_setup` row, one transaction inserts the marker, then the 13
  categories, then the 25 tasks (`is_default = TRUE`, each `budget_category_id` mapped from its
  template's code to the new category's id). Planned amounts start at 0.
- Two requests at once (e.g. React StrictMode's double fetch): both try to insert the marker; the
  unique key on `couple_user_id` makes the second wait and then fail, and its whole transaction
  rolls back. An outer method without a transaction catches that and just reads the data. So the
  defaults are created exactly once. A concurrency test proves it.
- The marker stays, so deleting all tasks or categories does NOT bring the defaults back. There
  is no "reset to defaults".

### Rules
- Couples can add their own tasks (`is_default = FALSE`) and categories.
- An "active selected package" means `selected_vendor_package_id` is set AND the status is not
  CANCELLED.
- Couples can delete any task, defaults included, except a task with an active selected package:
  400 `TASK_DELETE_NOT_ALLOWED` ("This task has a vendor package and can't be deleted"). A CANCELLED
  task that still has its package CAN be deleted. (Replaces the older "AWAITING_PAYMENT or CONFIRMED can't be deleted" rule, LP 13 Dec.)
- Category lock: changing `vendor_category_id` on a task with an active selected package gives
  400 `TASK_CATEGORY_LOCKED`. Sending the same value is fine. Leaving `vendorCategoryId` out of
  the PUT counts as a change (PUT replaces the field), so it's locked too (confirmed by LP, 13 Dec).
  A CANCELLED task's category can be changed, if the couple added the task.
- Default tasks (`is_default = TRUE`) keep their vendor category, also the ones without a vendor:
  the same 400 `TASK_CATEGORY_LOCKED` with its own message (LP, SMW-143). The PUT is compared with
  the saved category, so a default task changed before this rule can still be edited.
- A package can only be selected if its vendor category matches the task's (all the checks are in
  section 3, "Package selection for booking").
- A category that still has expenses can't be deleted: 400 `CATEGORY_HAS_EXPENSES` (move or
  delete the expenses first). Tasks in a deleted category become uncategorised
  (`ON DELETE SET NULL`). The delete locks the category row first, then checks for expenses, so
  an expense added at the same moment either waits and then fails, or is seen by the check; the
  CASCADE never removes it silently.
- Category names: the service trims and checks first (409 `BUDGET_CATEGORY_NAME_TAKEN`; renaming
  a category to its own name or changing its case is fine). If two requests slip past the check
  at once, the unique key error on `uk_budget_category_couple_name` becomes the same 409.
- An expense added while its category is being deleted gives 404 "Budget category not found"
  (shared row lock on POST/PUT, see 4), never 409 or 500.

### Ownership
Every query filters by the logged-in couple's id. An id of another couple, in the URL or in the
body (e.g. `budgetCategoryId`), gives 404, the same as an id that doesn't exist.

## 6. Indexes and DB checks

Indexes:
- `idx_task_couple_order (couple_user_id, display_order)`: the couple's task list, also serves
  the FK.
- `uk_couple_budget_couple (couple_user_id)`: one budget per couple, also serves the FK.
- `idx_task_category (vendor_category_id)` and `idx_task_package (selected_vendor_package_id)`:
  named indexes for the vendor FKs (MySQL would add unnamed ones anyway).
- SMW-107: `idx_task_budget_category (budget_category_id)`, `uk_budget_category_template_code
  (code)`, `uk_budget_category_couple_name (couple_user_id, name)` (also serves the FK),
  `idx_expense_couple_paid (couple_user_id, paid_on)`, `idx_expense_category (budget_category_id)`,
  `uk_couple_planning_setup_couple (couple_user_id)`.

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
- SMW-107: `chk_budget_category_planned`: `planned_amount >= 0`; `chk_expense_amount`: `amount > 0`.

No check uses an FK column, so ON DELETE actions on FK columns are allowed (MySQL forbids
ON DELETE on columns used in a CHECK).

| FK | ON DELETE | Why |
|---|---|---|
| task.couple_user_id → users | CASCADE | Tasks only make sense with their couple |
| couple_budget.couple_user_id → users | CASCADE | Same |
| budget_category, expense, couple_planning_setup .couple_user_id → users | CASCADE | Same |
| task.vendor_category_id, task_template.vendor_category_id → vendor_category | RESTRICT | Categories are fixed |
| task.selected_vendor_package_id → vendor_package | RESTRICT | Packages are only soft deleted |
| task.budget_category_id → budget_category | SET NULL | A deleted category leaves its tasks uncategorised |
| expense.budget_category_id → budget_category | CASCADE | The service refuses to delete a category with expenses (400). CASCADE, not RESTRICT, so deleting a user (which cascades to both tables) is never blocked |
| task_template.budget_category_code → budget_category_template(code) | RESTRICT | Seed data only |

## 7. Migrations

Timestamps are the real time when each file is written, later than every existing file.

SMW-65:
1. `V202611271547__task_create_and_seed_task_template.sql`
2. `V202611271556__task_create_task_and_couple_budget_tables.sql`

SMW-107 (after `V202612121800`):
3. `V<yyyyMMddHHmm>__task_create_budget_category_tables.sql`: `budget_category_template` + seed,
   `budget_category`.
4. `V<yyyyMMddHHmm>__task_link_task_to_budget_category.sql`: `task.budget_category_id`,
   `task_template.budget_category_code` + its values, templates 24–25.
5. `V<yyyyMMddHHmm>__task_create_expense_table.sql`
6. `V<yyyyMMddHHmm>__task_create_planning_setup_table.sql`

## 8. Open questions (Sprint 2)

- Booking sets the package when the request is sent, so AWAITING_VENDOR tasks have an active
  package and can't be deleted. A CANCELLED task with a package can be deleted while a booking
  still points to it. Decided by LP (13 Dec, built in Sprint 3): the booking keeps its own copy
  (package name, price, vendor, date), and `booking.task_id` uses ON DELETE SET NULL.
- For booking: block the same package on two active tasks. The task module doesn't check this yet,
  so the same package selected on two tasks counts twice in the budget.
- Undo of COMPLETED for tasks with a marketplace package: rules come with the booking flow.
- CONFIRMED → COMPLETED by the couple has no wedding-date check yet (nothing can reach CONFIRMED
  until bookings exist). A "successful booking" for early fund release = a completed booking with
  no complaints, so the booking module must decide when the couple may complete it. Sprint 3
  booking design (LP): only on or after the wedding date.

## 9. Decisions (LP, 27 Nov)

- Real FKs from `task.vendor_category_id` and `task_template.vendor_category_id` to
  `vendor_category`, and from `task.selected_vendor_package_id` to `vendor_package`. Plain `Long`
  in Java, ON DELETE RESTRICT. The seed finds categories by `code`.
- `task.selected_price` (nullable, >= 0) is a snapshot set when the couple selects a package.
  Booking updates it to the agreed price on confirmation (Sprint 2).
- ~~Remaining budget = `total_budget` − `selected_price` of every task with a package except
  CANCELLED − `external_price` of every task with an external vendor.~~ Replaced on 13 Dec, see 10.
  `estimated_cost` is planning only. Calculated, not stored.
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
- Templates: the 16 vendor tasks plus tasks without a vendor. ~~Couples can delete any task except
  AWAITING_PAYMENT or CONFIRMED ones (cancel first).~~ Replaced on 13 Dec, see 10.11.
- CANCELLED → NO_VENDOR is allowed after a couple cancel and after an admin-approved vendor cancel.
- Before payment either side can cancel at any time (AWAITING_VENDOR / AWAITING_PAYMENT → NO_VENDOR).
- After an unpaid expiry (14 days before the wedding) only EXTERNAL_VENDOR is possible for that
  task, except after an admin-approved vendor cancellation. The date rule lives in booking.

## 10. Decisions (LP, 13 Dec, SMW-107)

1. Default tasks and categories are created on first use, not at registration, with the
   `couple_planning_setup` marker so two requests at once can't create them twice. A concurrency
   test is required.
2. spent = sum of expenses; commitments = package prices + external prices; remaining = total −
   spent − commitments. The summary returns spent, packageCommitments, externalVendorCommitments,
   remaining, unallocated, overBudget and the per-category figures.
3. Expenses are only for costs that aren't on a vendor task (UI text in SMW-108).
4. Planned category amounts may add up to more than the total budget; unallocated goes negative.
5. Deleting a category that still has expenses: 400 `CATEGORY_HAS_EXPENSES`.
6. The couple may undo COMPLETED to NO_VENDOR or EXTERNAL_VENDOR, only for tasks without a
   marketplace package.
7. The 13 default categories and the 2 new templates are approved. No "reset to defaults".
8. SMW-109 is not on dev: no package wiring in SMW-107. SN adds a read-only package lookup later.
   (Done since: the lookup is on dev, see 11.)
9. Duplicate category name (per couple, case-insensitive, trimmed): 409 with a code, using the
   existing `DuplicateResourceException(message, code)`.
10. Paged expenses use `PageResponse`. Another couple's id, in the URL or the body: 404.
11. Delete: only a task with an active selected package (package set, status not CANCELLED) is
    blocked, 400 `TASK_DELETE_NOT_ALLOWED`. Default tasks and CANCELLED tasks can be deleted.
12. CANCELLED tasks: the couple can move them back to NO_VENDOR, which clears
    `selected_vendor_package_id` and `selected_price` so they can pick another vendor. The task
    keeps no booking history (that lives in the booking module later). A cancelled task's price
    never counts in the commitments.
13. Category lock: changing `vendor_category_id` on a task with an active selected package gives
    400 `TASK_CATEGORY_LOCKED`; the same value is fine. With the package lookup later, linking a
    package checks that its vendor category matches the task's.
14. The total budget can't go back to "not set". Once set, it can only be changed, down to 0 at the
    lowest. There's no `DELETE /budget`, and a PUT with a null total is a 400.
15. `BudgetCategoryResponse` is `id, name, plannedAmount, displayOrder` only (no `hasExpenses`).
    SMW-108 uses each category's spent from the summary to warn or disable Delete; 400
    `CATEGORY_HAS_EXPENSES` stays as the safety net.
16. Expense `paid_on` may be in the future and counts in spent right away (the remaining budget
    is the same either way). No date check.
17. The summary has `overAllocated` (unallocated < 0) next to `overBudget` (remaining < 0); both
    are false when no total is set. It also returns `plannedTotal` (sum of planned amounts).

## 11. Decisions (LP, 15 Dec, package selection)

Details are in section 3, "Package selection for booking".

1. No endpoint for selecting a package. Choosing a package is the booking request (19 Nov rules), so
   the task module only has the checks and one service method. Booking calls it in Sprint 3 and sets
   the status in the same transaction.
2. A package can be selected only if it's published, not deleted, its vendor is approved, and its
   vendor category matches the task's. A switched-off category is refused.
3. A task without a vendor category is refused. The category is never filled in from the package.
4. The price counts in the budget once the package is selected. It's a snapshot and stays until a
   package is selected again or booked.
5. A selected package that later becomes unpublished, deleted or unapproved is out of scope: the
   selection stays.
6. The same package on two tasks is left to booking (section 8).
