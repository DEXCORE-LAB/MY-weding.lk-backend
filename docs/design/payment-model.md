# Advance payment design with PayHere (SMW-132)

How a couple pays the booking fee (the advance) through PayHere, how that confirms a booking, and what
happens to the booking and the money when something changes. Design only, no code.

Written by KL. **Status: decided by LP, reviewed by SN and N.** Section 1 has the main rules, and section 11 the
decisions for special cases (F20 to F31 and G1 to G4).

**What is built when:** everything here is for Sprint 4, except the date change request. That comes **after Sprint 4**
and is marked that way (section 7).

## 1. Rules

**Paying**

- The booking fee is 10 to 20% of the package price. The booking already stores its own copy in
  `booking.booking_fee`, so payment never calculates the price again.
- The platform collects only the booking fee. The couple pays the rest directly to the vendor.
- The couple can pay as soon as the vendor accepts.
- The vendor sets the payment deadline on each package: from the wedding day (0) up to 90 days before it.
- The couple always gets at least 3 days to pay, but never past the wedding day.
- After an unpaid booking expires, the couple can book any vendor for that task again.
- An accepted but unpaid booking doesn't hold a place. Only payment confirms.

**Places**

- The wedding time is morning, evening or full day. A full day uses both halves.
- The vendor sets how many bookings they take per half day. The default is 1.

**The money**

- The fee is held until after the wedding, then an admin releases it to the vendor.
- The vendor chooses on each package if the fee is refundable. This decides what happens when the couple
  cancels or clears the date and, after Sprint 4, when they go ahead with a date the vendor declined.
- Refundable means: the couple can cancel and get the full fee back until the day before the wedding.
- If the vendor cancels and an admin approves it, the couple always gets the fee back.
- PayHere's charge comes out of the vendor's advance, not out of the couple's pocket.
- Releases and refunds are simulated: an admin marks them as done, no money moves automatically.
- We never see or store card details.

**"Held" is our own status.** PayHere has no feature for holding money until a wedding. Its card hold lasts
only 7 days. PayHere settles the money to the platform's bank account after 2 bank days, and we record that
it still belongs to the couple's booking.

**Settings** (application properties):

| Setting | Default |
|---|---|
| Longest payment deadline before the wedding | 90 days |
| Shortest time to pay | 3 days |
| Vendor's time to answer a date change (after Sprint 4) | 7 days |
| Couple's time to decide on a date change (after Sprint 4) | 3 days |

All dates use the date in Sri Lanka, like bookings already do.

## 2. From accepted to paid

```mermaid
sequenceDiagram
    actor Couple
    participant Web as Our frontend
    participant API as Our backend
    participant PH as PayHere
    Note over API: Vendor accepts, booking is ACCEPTED, pay-by date is saved
    Couple->>Web: Pay booking fee
    Web->>API: POST /couple/payments/checkout
    API->>API: Check the booking, save payment (PENDING)
    API-->>Web: Form fields + hash
    Web->>PH: Post the form, browser leaves our site
    Couple->>PH: Pays on PayHere's page
    PH->>API: POST notify URL (signed)
    API->>API: Verify, payment HELD, booking CONFIRMED
    PH-->>Web: Browser goes to the return URL
    Web->>API: GET /couple/payments/{id} until it has a result
    API-->>Web: HELD, show "Booking confirmed"
```

1. The vendor accepts. The booking is `ACCEPTED`, the task is `AWAITING_PAYMENT`, and the pay-by date is saved
   on the booking.
2. The Payments page shows the fee, the pay-by date and whether the fee is refundable. The couple sees all
   three before they pay.
3. The couple presses **Pay booking fee** and enters first name, last name, address and city, because PayHere
   requires them.
4. The backend locks the booking and checks it (section 8). It saves a new `payment` row as `PENDING` and
   returns the form fields with the hash.
5. The browser posts the form to PayHere, and the couple pays there.
6. PayHere calls our notify URL. The backend verifies the message (section 5).
7. In one transaction: the payment becomes `HELD`, the booking `CONFIRMED`, the task `CONFIRMED`, and the
   package is locked.
8. If the vendor has no room left for that half day, the same transaction cancels the other couples' `PENDING`
   and `ACCEPTED` bookings that no longer fit (section 6). Their tasks go back to `NO_VENDOR`.
9. The couple comes back to our site. The page asks our backend for the result. It never decides from the URL,
   because PayHere sends no status to the return URL and anyone can type that address.

### The pay-by date

It is worked out once, when the vendor accepts, and saved in `booking.pay_by`:

```text
pay_by = the later of (wedding date - deadline days) and (accept date + 3 days),
         but never later than the wedding date
```

The couple can pay until the end of that day. Examples for a wedding on 20 Feb 2027 and a deadline of 30 days:

| Vendor accepts on | Pay by | Why |
|---|---|---|
| 5 Jan | 21 Jan | 30 days before the wedding |
| 20 Jan | 23 Jan | The deadline is only 1 day away, so the couple gets 3 days |
| 1 Feb | 4 Feb | The deadline has passed, so the couple gets 3 days |
| 18 Feb | 20 Feb | 3 days would go past the wedding day |

### The daily job: expiry, completed and reminders

A daily job at 01:00 changes `ACCEPTED` bookings to `EXPIRED` when their pay-by date has passed, and sets the
task to `NO_VENDOR`. The hour after midnight gives a payment that was started late in the evening time to
finish. The checkout also checks the date itself, so a late job never lets anyone start a payment late. The
project has no scheduled jobs yet, so this will be the first one.

- A booking whose payment had the wrong amount doesn't expire until the refund is done. Then the couple gets at
  least 3 new days (F20).
- `PENDING` bookings expire the day after the wedding date, and their task goes to `NO_VENDOR` (F24).
- `CONFIRMED` bookings become `COMPLETED` the day after the wedding date, and their task too. An open complaint
  doesn't stop this, but it still stops the release of the money (F26).
- The same job sends the reminder emails (F25).

### What the booking copies from the package

Copied when the request is sent, like the price today, so later package edits change nothing for this couple:

| Booking column | From |
|---|---|
| `payment_deadline_days` | The package's deadline |
| `fee_refundable` | The package's refund option |
| `wedding_time` | The couple's wedding details |

`pay_by` is null until the vendor accepts, and is cleared when the booking goes back to `PENDING`.

## 3. Payment statuses

One booking can have several payment rows, one for each time the couple goes to PayHere.

**Stored in the `payment` table:**

| Status | Meaning |
|---|---|
| PENDING | The couple was sent to PayHere, no final answer yet |
| FAILED | The payment failed or the couple cancelled it on PayHere. They can try again |
| NEEDS_REVIEW | A signed success message, but with the wrong amount or currency. An admin refunds it (F20) |
| HELD | Paid. The money is kept until after the wedding |
| RELEASED | An admin marked it as paid out to the vendor |
| REFUND_DUE | We received money that must go back to the couple |
| REFUNDED | An admin marked the refund as done |
| DISPUTED | The couple's bank opened a chargeback. An admin decides |
| CHARGED_BACK | The dispute was lost, the bank took the money back (F23) |

**Only shown, never stored.** They are worked out from the booking, so they can't get out of step:

| Status | When |
|---|---|
| DUE | Booking `ACCEPTED`, pay-by date not passed |
| EXPIRED | Booking `EXPIRED` and never paid |

**Allowed moves:**

| From | To | Trigger |
|---|---|---|
| PENDING | HELD | Verified success, and the booking can be confirmed |
| PENDING | FAILED | Verified failure or cancel, or no payment found after 24 hours |
| PENDING | REFUND_DUE | Verified success, but the booking can't be confirmed any more (section 6) |
| PENDING or FAILED | NEEDS_REVIEW | Verified success with the wrong amount or currency |
| NEEDS_REVIEW | REFUND_DUE | Admin |
| FAILED | HELD or REFUND_DUE | The success message arrives after a failed one for the same order |
| HELD | RELEASED | Admin, after the wedding date saved on the booking |
| HELD | REFUND_DUE | The couple ends a booking with a refundable fee, or an admin approves the vendor's cancellation |
| RELEASED | REFUND_DUE | An admin approves the vendor's cancellation after an early release |
| REFUND_DUE | REFUNDED | Admin marks the refund as done |
| Any status except CHARGED_BACK | DISPUTED | PayHere reports a chargeback, also when its success message never came |
| DISPUTED | The status before it, or REFUND_DUE | Admin: dispute won (F23) |
| DISPUTED | HELD or REFUND_DUE | Admin: dispute won, and the success message hadn't come before the chargeback |
| DISPUTED | CHARGED_BACK | Admin: dispute lost (F23) |

Every other move is refused. A late "failed" message can never undo `HELD`, and a late "success" can never undo
`DISPUTED`, `REFUNDED` or `CHARGED_BACK`.

## 4. How payment maps to booking and task

| Situation | Payment | Booking | Task |
|---|---|---|---|
| Accepted, not paid yet | DUE (shown) | ACCEPTED | AWAITING_PAYMENT |
| On PayHere's page | PENDING | ACCEPTED | AWAITING_PAYMENT |
| Payment failed | FAILED | ACCEPTED | AWAITING_PAYMENT |
| Paid | HELD | CONFIRMED | CONFIRMED |
| Not paid in time | EXPIRED (shown) | EXPIRED (new) | NO_VENDOR |
| The vendor hasn't answered by the day after the wedding (F24) | None | EXPIRED (new) | NO_VENDOR |
| The vendor is full, before this couple paid | None | CANCELLED, by SYSTEM (new) | NO_VENDOR |
| Money arrived too late | REFUND_DUE, then REFUNDED | Unchanged | Unchanged |
| Couple cancels after paying, refundable | REFUND_DUE, then REFUNDED | CANCELLED, by COUPLE | CANCELLED |
| Couple cancels after paying, not refundable | HELD, RELEASED after the original wedding date | CANCELLED, by COUPLE | CANCELLED |
| Couple clears the date after paying | Same two cases | CANCELLED, by COUPLE | CANCELLED |
| Admin approves the vendor's cancellation | REFUND_DUE, then REFUNDED | CANCELLED, by VENDOR | CANCELLED |
| After Sprint 4: date change applied, vendor accepted | HELD, release moves to the new date | CONFIRMED, with the new date | CONFIRMED |
| After Sprint 4: date change applied, vendor declined | Same two cases as a couple cancel | CANCELLED, by COUPLE | CANCELLED |
| Wedding is over, from the day after it | HELD, then RELEASED | COMPLETED, by the daily job | COMPLETED |
| Dispute lost before the wedding day | CHARGED_BACK | CANCELLED, by SYSTEM | CANCELLED |
| Dispute lost on or after the wedding day | CHARGED_BACK | Unchanged, COMPLETED stays COMPLETED | Unchanged |

`CONFIRMED` is set only by a verified payment. No endpoint lets a couple, vendor or admin set it.

**The couple can mark a `CONFIRMED` task as done** only on or after the wedding date. This changes the task, not the
booking. So the task can already be `COMPLETED` when the daily job completes the booking, or when the booking is
cancelled on the wedding day because an admin approved the vendor's cancellation. Both must work.

**The place is free at once** when a confirmed booking is cancelled, because only `CONFIRMED` bookings are
counted (section 6).

**The original wedding date** is simply `booking.wedding_date`. A cancelled booking keeps the date it had, and a
moved booking (after Sprint 4) has the new date. So one rule covers every release: from the day after
`booking.wedding_date`.

## 5. How the notify URL confirms a payment

PayHere sends a server-to-server POST to:

`POST /api/v1/payments/payhere/notify` with `application/x-www-form-urlencoded`, not JSON

It must be public, because PayHere has no login. The signature is the proof. This exact path is added to
`PublicEndpoints.POST`, which is a shared file, so LP approves that change.

### Checks, in this order

| # | Check | If it fails |
|---|---|---|
| 1 | The needed fields are there | 400, nothing changes |
| 2 | `merchant_id` is ours | 400, nothing changes |
| 3 | `md5sig` is correct | 400, nothing changes |
| 4 | `order_id` belongs to one of our payments | 200, log an error for an admin to check |
| 5 | The payment's current status allows this move | 200, nothing changes |
| 6 | For a success: amount and currency are the ones we saved | 200, payment `NEEDS_REVIEW` (F20) |

The signature:

```text
md5sig = UPPER(MD5(merchant_id + order_id + payhere_amount + payhere_currency + status_code
                   + UPPER(MD5(merchant_secret))))
```

- Use the text exactly as PayHere sent it. Turning the amount into a number first can change the result.
- Compare in constant time (`MessageDigest.isEqual`).
- MD5 is PayHere's choice and we can't change it. That's why checks 4 and 6 matter too.

### What each status code does

| `status_code` | Meaning | Payment |
|---|---|---|
| 2 | Success | HELD, REFUND_DUE or NEEDS_REVIEW |
| 0 | Pending | Stays PENDING |
| -1 | Cancelled by the customer | FAILED |
| -2 | Failed | FAILED |
| -3 | Chargeback | DISPUTED |

### We expect the worst from the messages

PayHere's documentation doesn't say how often or in which order messages come, or whether a missed one is sent
again. So the design works when a message arrives twice, late, in the wrong order, or never:

| Worst case | What we do |
|---|---|
| **Twice** | The payment's current status decides, read after the locks below. A message that would change nothing gets 200 |
| **Twice at the same moment** | The second one waits for the locks, then sees the new status |
| **Same order paid twice** | The second PayHere payment id gets its own row as `REFUND_DUE` |
| **Late** | A success after the booking was cancelled, expired or moved is refunded (F22). It never confirms anything |
| **"Failed" or "pending" after "success"** | Ignored. Only the allowed moves in section 3 are possible |
| **"Success" after "failed"** | Counts, with all the normal checks |
| **"Chargeback" before "success"** | The payment becomes `DISPUTED` and confirms nothing. A success that comes later changes nothing either |
| **Never** | We ask PayHere ourselves (below) |
| **We crash while handling it** | The transaction rolls back and we don't answer 200. If PayHere doesn't send it again, asking them finds it |

**Lock order.** The same as everywhere else (section 6): the vendor, the booking, the payment, the package, then the
task. We first find the payment by `order_id` without a lock, only to know its booking and vendor. After taking the
locks we read the payment again, and only that status counts.

**Asking PayHere ourselves.** A job uses the Retrieval API to search by `order_id`:

- For payments still `PENDING` after 15 minutes. It uses the same amount, currency and booking checks as the
  notify URL, and handles every payment PayHere returns for that order.
- If PayHere has no payment after 24 hours, the row becomes `FAILED`. Then we ask once a day for 7 more days, so a
  very late payment is still found and refunded.
- If PayHere doesn't answer, nothing changes and the job tries again. An error never counts as "not paid".

**A chargeback message can also get lost.** So before an admin releases or refunds a fee, the backend asks the
Retrieval API again. If PayHere shows a chargeback, the payment becomes `DISPUTED` instead. If PayHere doesn't
answer, the admin gets 503 and tries again later.

The Retrieval API needs its own key (App ID and App Secret). PayHere allows 20 calls in 10 seconds.

### What we never store or log

PayHere also sends the card holder's name, the masked card number and the expiry date. We ignore them. Logs
contain only our booking id and payment id.

## 6. Places and problem cases

### Wedding time

`wedding_details.wedding_time` is new: `MORNING`, `EVENING` or `FULL_DAY`. Each booking keeps its own copy.

**Couples who have no time saved yet:**

- We don't guess. The new column is empty for them, on their wedding details and on their bookings.
- They can still use everything else, but a new booking request needs a time (400 `WEDDING_TIME_REQUIRED`).
- Their open bookings stay open, but the vendor can't accept them and the couple can't pay until a time is
  saved. The page asks the couple for it.
- Saving the time for the first time works like a date change does today: `PENDING` bookings get the time,
  and `ACCEPTED` ones get it and go back to `PENDING`, because the vendor accepted without knowing it.
- No couple can have a `CONFIRMED` booking without a time, because nothing sets `CONFIRMED` before payments
  exist.
- After that, the time can be changed but not removed while the couple has open or confirmed bookings (409
  `WEDDING_TIME_HAS_BOOKINGS`). With a `CONFIRMED` booking, changing it follows section 7.
- If one save clears both the date and the time, the rules for clearing the date decide (section 7).

The time is part of `GET` and `PUT /api/v1/couple/wedding`, of the date change event (also sent when only the time
changes), and of the locked read that booking uses.

**`PUT /couple/wedding` replaces every field.** An old page that doesn't know the time would clear it. So the backend
and frontend changes go out together.

### Counting places

`vendor.max_bookings_per_half_day` is new, default 1 and at least 1. It becomes the 8th field of
`PUT /api/v1/vendor/me`. If the field is missing, the saved value stays. For one vendor and date:

| Booking | Uses |
|---|---|
| MORNING | 1 place in the morning |
| EVENING | 1 place in the evening |
| FULL_DAY | 1 place in the morning and 1 in the evening |

- Only `CONFIRMED` bookings use a place. Every booking counts, also two from the same couple.
- A vendor who takes 1 booking per half day and has a confirmed morning can still take an evening, but no
  full day.
- When the vendor is full for a request's time, sending or accepting that request answers 409 `VENDOR_FULL`.
- If the vendor lowers the number, confirmed bookings stay. They only can't take new ones.

### Sending and accepting a request

- **Sending** copies the deadline, the refund option and the wedding time to the booking (section 2), and checks
  `WEDDING_TIME_REQUIRED` and `VENDOR_FULL`. The check for `DATE_CHANGE_OPEN` comes after Sprint 4.
- **Accepting** locks the vendor, then the booking. Then it checks `VENDOR_FULL` and `WEDDING_TIME_REQUIRED`, and
  sets `pay_by`. Today it locks only the booking, and the vendor's row can be locked only by user id. This needs a new
  lock by vendor id.

### Making "first to pay" safe

A unique key can't count places, so a lock protects them:

1. The transaction locks the vendor's row first. Two payments for the same vendor then wait for each other.
2. It counts the vendor's confirmed bookings for that date with a locking read. A normal read could show old
   data under MySQL's default isolation level, even after waiting for the lock.
3. If there is a place, the booking is confirmed. If not, the payment becomes `REFUND_DUE`.
4. If a half day is now full, the other couples' `PENDING` and `ACCEPTED` bookings that no longer fit are
   cancelled, by `SYSTEM`. Bookings that still fit stay as they are.

Every flow takes its locks in the same order: the couple's wedding details, vendors by id, bookings by id,
payments by id, packages by id, then tasks. If the database still stops a transaction because of a deadlock, it runs
again in a new one.

**Tasks are locked too.** Every task change, by the couple or by booking, locks the task row first. Today there is no
lock, so an edit by the couple could put an old status back.

### Locking and unlocking a package

- A package is locked when a booking for it is `CONFIRMED`.
- It unlocks when it has no `CONFIRMED` booking left: after a cancel, clearing the date, a lost dispute or
  `COMPLETED`.
- The package row is locked in the database while `locked` is set or cleared. Publish and unpublish must lock the row
  too, because today they could write an old value back.
- Every flow that confirms or ends a `CONFIRMED` booking locks the vendor first and counts with a locking read. If not,
  two bookings of one package that end at the same moment could each still see the other one, and the package would
  stay locked.

### Problem cases

| Case | What happens |
|---|---|
| Same message arrives twice | The second one changes nothing and gets 200 |
| Two couples pay for the vendor's last place | The first one processed is confirmed. The other gets a full refund (F21) |
| Couple pays twice (two tabs) | The first payment is `HELD`, the second is `REFUND_DUE` |
| Booking cancelled or expired while the couple was on PayHere | `REFUND_DUE` (F22) |
| Date or time changed while the couple was on PayHere | `REFUND_DUE`. The payment keeps the date and time it was made for, so it can't confirm another one |
| Couple closes the browser after paying | Still confirmed, because the notify URL doesn't need the browser |
| Couple is back before the notify message | The page says "We're checking your payment" and asks again |
| Someone opens the return URL without paying | Nothing changes |
| Someone sends a fake notify message | The signature check refuses it |

Before paying, the couple sees that another couple can still take the vendor's last place first, and that they
then get a full refund.

## 7. Changing the wedding date or time after paying

This section is for couples with at least one `CONFIRMED` booking. Without one, a change works as today: open bookings
get the new date and time, and `ACCEPTED` ones go back to `PENDING`.

| Part | When |
|---|---|
| Changing the date or time is refused with 409 `DATE_CHANGE_NEEDS_VENDORS` | Sprint 4 |
| Clearing the date | Sprint 4 |
| The date change request: the flow, statuses, going ahead, both tables, its endpoints, `DATE_CHANGE_OPEN`, and F28 to F30 | After Sprint 4 |

### In Sprint 4

- A new date or time answers 409 `DATE_CHANGE_NEEDS_VENDORS` and nothing changes, also not the open bookings. The page
  tells the couple to contact support.
- F31 is about the date change request too. In Sprint 4, unpaid bookings move only when the couple has no `CONFIRMED`
  booking.

### Clearing the date (Sprint 4)

- `CONFIRMED` bookings are cancelled at once, with the same refund choice. No vendor is asked.
- The couple must confirm it first, with `"confirmCancelBookings": true` in `PUT /couple/wedding`. The date change event
  passes it on to booking. Without it, the answer is 409 `CONFIRM_CANCEL_BOOKINGS`, and the page lists each booking and
  says if its fee comes back.
- From the wedding day on, the date can't be cleared while there are `CONFIRMED` bookings (409 `CANCEL_TOO_LATE`),
  the same as cancelling (G3).
- `PENDING` and `ACCEPTED` bookings still block clearing the date, as today. The couple cancels those first.
- After Sprint 4, it also closes an open date change request.

**Everything from here to the end of section 7 comes after Sprint 4.**

### The flow (after Sprint 4)

1. The couple asks for a new date or time. Nothing changes yet, and the page says what can happen.
2. Every vendor with a `CONFIRMED` booking is asked. They have 7 days. No answer means declined.
3. A vendor can only accept if they have a place on the new date. Accepting doesn't hold that place.
4. When every vendor has answered, or the time is up, the couple sees all answers. For each declined vendor the
   page says that the booking will be cancelled, and if the fee comes back.
5. The couple decides. If they don't go ahead, nothing changes.
6. If they go ahead, everything happens in one transaction (below).

### Statuses (after Sprint 4)

No new booking status. The booking stays `CONFIRMED`, and the change is stored separately:

| Request status | Meaning |
|---|---|
| WAITING_FOR_VENDORS | At least one vendor still has to answer |
| READY_TO_DECIDE | All answers are in. The couple decides |
| APPLIED | The couple went ahead. Final |
| CLOSED | Nothing was changed. Final |

`closed_reason` says why: `WITHDRAWN`, `NOT_WANTED`, `NOT_DECIDED`, `TOO_LATE` or
`DATE_CLEARED`.

| Answer | Meaning |
|---|---|
| WAITING | Not answered yet |
| ACCEPTED | The vendor can do the new date |
| DECLINED | The vendor said no, didn't answer in time, or has no place any more |

`decline_reason` keeps those three apart: `VENDOR`, `NO_ANSWER` or `VENDOR_FULL`. An answer is final, so what
the couple sees doesn't change under them, except in the two cases below.

- **The couple pays a vendor while a request is open.** That vendor is added with the answer `WAITING` and their own
  answer time (F29), and the request goes back to `WAITING_FOR_VENDORS`. The couple can't go ahead before this
  vendor has answered or their time is up. The other answers stay. If there isn't one full day left for the vendor
  to answer, the request closes as `TOO_LATE` and nothing changes.
- **A confirmed booking is cancelled while a request is open.** Its answer no longer counts. If no confirmed
  booking is left, the couple can go ahead at once.

### Going ahead (after Sprint 4)

The couple sends the version of the request they saw. If the answers changed since then, nothing is applied and
they get the new result to look at. So a booking is never cancelled without the couple having seen it.

In one transaction:

1. Lock the couple's wedding details, then the request, the vendors and the bookings, in the order from section 6.
2. Check again that every vendor who accepted still has a place. The couple's own bookings that are moving don't
   count against themselves, for example when a morning becomes a full day on the same date.
3. If a place is gone, change no booking and no date. That answer becomes `DECLINED` with `VENDOR_FULL`, and the
   couple decides again (F28).
4. Otherwise:

| Booking | What happens |
|---|---|
| CONFIRMED, vendor accepted | Gets the new date and time, stays `CONFIRMED`, keeps the paid fee. No second payment. The release date moves with it |
| CONFIRMED, vendor declined, refundable | `CANCELLED` by COUPLE, payment `REFUND_DUE` |
| CONFIRMED, vendor declined, not refundable | `CANCELLED` by COUPLE and keeps the old date. The fee is released after that date |
| PENDING or ACCEPTED | Gets the new date and time and is `PENDING` (F31) |

5. The wedding details get the new date and time, and the request becomes `APPLIED`.
6. If a vendor is now full on the new date, bookings that no longer fit are cancelled, as in section 6.

### Tables (after Sprint 4)

**`date_change_request`**

| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| couple_user_id | BIGINT | FK users |
| old_date, new_date | DATE | |
| old_time, new_time | VARCHAR(10) | MORNING, EVENING, FULL_DAY |
| status | VARCHAR(20) | |
| closed_reason | VARCHAR(20) | Only when CLOSED |
| decide_by | DATE | Null until READY_TO_DECIDE |
| version | BIGINT | Goes up with every change to the request or its answers |
| finished_at | DATETIME(6) | When it was applied or closed |
| created_at, updated_at | DATETIME(6) | |
| open_flag | TINYINT, generated | 1 while open, else null. Unique with `couple_user_id`, so only one can be open |

**`date_change_answer`**

| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| request_id, booking_id | BIGINT | FKs, unique together |
| answer | VARCHAR(10) | |
| decline_reason | VARCHAR(20) | Only when DECLINED |
| answer_by | DATE | Last day to answer |
| answered_at | DATETIME(6) | |
| created_at, updated_at | DATETIME(6) | |

Both tables belong to the booking module. The daily job at 01:00 then also closes the vendors' answer time and
requests nobody decided on. Every action checks the dates itself too.

## 8. Planned API and tables

Nothing in this section exists yet, unless it says so. The date change request comes after Sprint 4: its endpoints,
`DATE_CHANGE_OPEN` and the decisions F28 to F30.

### Payment endpoints

| Method and path | Who | Purpose |
|---|---|---|
| `GET /api/v1/couple/payments` | Couple | One item per accepted, paid or expired booking, with its status and dates |
| `POST /api/v1/couple/payments/checkout` | Couple | Start a payment |
| `GET /api/v1/couple/payments/{id}` | Couple | One payment, for the return page |
| `POST /api/v1/payments/payhere/notify` | PayHere | Section 5 |
| `GET /api/v1/vendor/payments?page=&size=` | Vendor | Held and released fees (F27) |
| `GET /api/v1/admin/payments?status=&page=&size=` | Admin | List for payouts, refunds and problems |
| `POST /api/v1/admin/payments/{id}/release` | Admin | HELD to RELEASED |
| `POST /api/v1/admin/payments/{id}/refund-due` | Admin | NEEDS_REVIEW to REFUND_DUE (F20) |
| `POST /api/v1/admin/payments/{id}/refunded` | Admin | REFUND_DUE to REFUNDED |
| `POST /api/v1/admin/payments/{id}/dispute` | Admin | Body `{"outcome": "WON"}` or `LOST` (F23) |
| `PUT /api/v1/admin/payments/{id}/release-hold` | Admin | Stop or allow the release (F26) |

### Booking endpoints

| Method and path | Who | Purpose |
|---|---|---|
| `POST /api/v1/couple/bookings/{id}/cancel` | Couple | Exists. Must also allow `CONFIRMED`, until the day before the wedding (then 409 `CANCEL_TOO_LATE`) |
| `POST /api/v1/admin/bookings/{id}/cancel-for-vendor` | Admin | Approve the vendor's cancellation |

**After Sprint 4**, for the date change request:

| Method and path | Who | Purpose |
|---|---|---|
| `POST /api/v1/couple/date-changes` | Couple | Ask for a new date or time |
| `GET /api/v1/couple/date-changes/current` | Couple | The open request with all answers |
| `POST /api/v1/couple/date-changes/{id}/apply` | Couple | Go ahead. Body `{"version": 4}` |
| `POST /api/v1/couple/date-changes/{id}/close` | Couple | Withdraw it, or keep the old date |
| `GET /api/v1/vendor/date-changes` | Vendor | Requests waiting for an answer |
| `POST /api/v1/vendor/date-changes/{answerId}/accept` and `/decline` | Vendor | Answer |

### Wedding details endpoints

`GET` and `PUT /api/v1/couple/wedding` exist. They also get `weddingTime`, and `PUT` gets `confirmCancelBookings`.
New answers of `PUT` in Sprint 4:

| Answer | Code | When |
|---|---|---|
| 409 | DATE_CHANGE_NEEDS_VENDORS | A new date or time while there are `CONFIRMED` bookings. The page tells the couple to contact support |
| 409 | CONFIRM_CANCEL_BOOKINGS | Clearing the date with `CONFIRMED` bookings, without `"confirmCancelBookings": true` |
| 409 | CANCEL_TOO_LATE | Clearing the date with `CONFIRMED` bookings, on or after the wedding day |
| 409 | WEDDING_TIME_HAS_BOOKINGS | Removing the time while there are open or confirmed bookings |

Clearing the date with open bookings answers 409 `WEDDING_DATE_HAS_OPEN_REQUESTS`, as today.

### Checkout

Body: `{"bookingId": 12}`. Answer 201:

```json
{"paymentId": 41,
 "actionUrl": "https://sandbox.payhere.lk/pay/checkout",
 "fields": {"merchant_id": "...", "order_id": "...", "items": "Booking fee for booking 12",
            "currency": "LKR", "amount": "80000.00", "hash": "...",
            "return_url": "...", "cancel_url": "...", "notify_url": "...",
            "email": "...", "phone": "...", "country": "Sri Lanka"}}
```

- The frontend adds first name, last name, address and city to the form and posts it straight to PayHere. They
  aren't part of the hash, so they never need to reach our backend.
- The amount always comes from the booking, never from the request. It has 2 decimals and no commas.
- The hash is made only in the backend, because it needs the merchant secret:
  `UPPER(MD5(merchant_id + order_id + amount + currency + UPPER(MD5(merchant_secret))))`
- Every try gets a new random `order_id`. PayHere doesn't check that order ids are unique.

| Answer | Code | When |
|---|---|---|
| 404 | | Booking not found, or another couple's |
| 409 | BOOKING_NOT_PAYABLE | The booking isn't `ACCEPTED` |
| 409 | WEDDING_TIME_REQUIRED | The booking has no wedding time yet |
| 409 | PAYMENT_DEADLINE_PASSED | The pay-by date has passed |
| 409 | VENDOR_FULL | No place left for that date and time |
| 409 | PAYMENT_UNDER_REVIEW | An earlier payment is `NEEDS_REVIEW`, its refund isn't done yet, or it is `DISPUTED` |
| 503 | PAYMENTS_NOT_CONFIGURED | The PayHere keys are missing |

### Table `payment` (MySQL, module `modules/payment`)

| Column | Type | Notes |
|---|---|---|
| id | BIGINT | PK |
| booking_id | BIGINT | FK booking |
| couple_user_id | BIGINT | FK users |
| vendor_id | BIGINT | FK vendor |
| order_id | VARCHAR(40) | Indexed. Ours, new for every checkout |
| payhere_payment_id | VARCHAR(40) | Unique, null until PayHere answers |
| amount | DECIMAL(12,2) | Copied from the booking |
| currency | CHAR(3) | LKR |
| received_amount, received_currency | DECIMAL(12,2), CHAR(3) | What PayHere says was paid |
| wedding_date, wedding_time | DATE, VARCHAR(10) | What this payment was made for. Checked when it confirms |
| status | VARCHAR(20) | Section 3, stored statuses only |
| status_before_dispute | VARCHAR(20) | Only for DISPUTED |
| release_hold | BOOLEAN | An admin stopped the release (F26) |
| payhere_status_code | SMALLINT | The last code, so the page can say "cancelled" or "failed" |
| payhere_fee | DECIMAL(12,2) | Null until known |
| paid_at, released_at, refunded_at | DATETIME(6) | |
| handled_by_user_id | BIGINT | The admin who did the last admin step |
| created_at, updated_at | DATETIME(6) | |

- `order_id` is not unique on purpose. If PayHere takes two payments for one order, the second one gets its own
  row as `REFUND_DUE`.
- The vendor receives `amount - payhere_fee`. The notify message doesn't contain the fee. The Retrieval API does,
  so it's filled from there.
- Refunds are always the full amount received.

### Changes in other modules

| Where | Change | Owner |
|---|---|---|
| `vendor_package` | `payment_deadline_days` (0 to 90), `fee_refundable` | SN |
| Package API and form | Both fields in the create and update requests, the responses, the package form and the lookup booking copies from. Changing them counts as one of the 2 edits per month | SN |
| `vendor` | `max_bookings_per_half_day`, default 1, minimum 1 | SN |
| Vendor profile API and form | `max_bookings_per_half_day` as the 8th field of `PUT /api/v1/vendor/me`, and in the business profile form (section 6) | SN |
| Vendor service | A method that locks a vendor's row by vendor id and returns the number of places | SN |
| Package lock | Setting and clearing `vendor_package.locked` with the package row locked. The column exists, but nothing sets it yet. Publish and unpublish lock the row too (section 6) | SN |
| `booking` | `wedding_time`, `payment_deadline_days`, `fee_refundable`, `pay_by`, `last_payment_email_on` | SN |
| `booking` checks | A new migration: status `EXPIRED`, and `SYSTEM` for `cancelled_by` | SN |
| Booking service | `confirmPaid`, cancel for `CONFIRMED`, counting places, the new checks and locks when sending and accepting (section 6). After Sprint 4: date change requests | SN |
| Admin cancel-for-vendor endpoint | `POST /api/v1/admin/bookings/{id}/cancel-for-vendor` | SN |
| Daily job | Expiry, `CONFIRMED` to `COMPLETED` the day after the wedding for the booking and its task, and the reminder emails (section 2). `COMPLETED` exists, but no code sets it for bookings. Releasing the money doesn't wait for it | SN |
| Wedding date listener | Must also handle `CONFIRMED` bookings, the wedding time and `confirmCancelBookings`. Today it moves only `PENDING` and `ACCEPTED` ones | SN |
| Booking pages, frontend | The badge and text for `EXPIRED` and for a cancel by `SYSTEM`, for the couple and the vendor. Today a `SYSTEM` cancel would show "You cancelled" to the couple and "by you" to the vendor | SN |
| Vendor's bookings page, frontend | `EXPIRED` in the Closed tab, and a tab for `CONFIRMED` and `COMPLETED` | SN |
| `wedding_details` | `wedding_time` | N |
| Wedding details API and page | `weddingTime` in `GET` and `PUT /api/v1/couple/wedding`, and `confirmCancelBookings` in `PUT`. Backend and frontend go out together (section 6) | N |
| Date change event and locked read | Both also carry the time. The event is also sent when only the time changes, and it passes on `confirmCancelBookings` | N |
| Wedding details service, after Sprint 4 | A new method that saves the new date and time inside the booking module's transaction. It keeps the venue and district and doesn't send the date change event. Today's `save` refuses to run in a transaction | N |
| `TaskService` moves | To `CONFIRMED`, `CANCELLED` and `COMPLETED` for booking. The move to `COMPLETED` accepts a task that is already `COMPLETED`, and the move to `CANCELLED` accepts a `COMPLETED` task too | N |
| `TaskService` rule for couples | A `CONFIRMED` task can be marked as done only on or after the wedding date | N |
| `TaskService` lock | Every task change locks the task row first (section 6) | N |

The database checks only that the deadline isn't negative, because the maximum of 90 is a setting.

**Packages and bookings that exist already** need a value for the new columns. They get 14 days and not
refundable, because that is closest to the old rules (G1).

### Which module does what

- Payment calls `BookingService.confirmPaid`, and booking calls `TaskService`, all in one MySQL transaction.
- When a confirmed booking is cancelled, booking publishes an event that payment handles **inside the same
  transaction**, like `WeddingDateChangedEvent` today. Then the two modules don't call each other in a circle.
- Emails go out after the commit, so a failed email never undoes a payment.

**task-model.md must change with this** (N):

- Payment to task: one transaction instead of the planned `PaymentSucceededEvent` after the commit.
- Remove "expiry 14 days before the wedding" and "advance only 30 to 14 days before".
- Remove "no new marketplace requests in the last 14 days".
- Remove the rule that after an expiry the couple can only switch to an external vendor.
- The moves between statuses:

| From | To | When |
|---|---|---|
| AWAITING_VENDOR | NO_VENDOR | As today, and also when the vendor is full or an unanswered request expires |
| AWAITING_PAYMENT | NO_VENDOR | The vendor is full (not on the first payment), the booking expires, or either side cancels before payment |
| AWAITING_PAYMENT | AWAITING_VENDOR | After a date or time change. Already in the code |
| CONFIRMED | CANCELLED | As planned there, and also after clearing the date or a lost dispute. After Sprint 4 also after a declined date change |
| CONFIRMED | COMPLETED | By booking the day after the wedding, or by the couple on or after the wedding date |
| COMPLETED | COMPLETED | By booking only, when the couple marked it as done first. Nothing changes |
| COMPLETED | CANCELLED | By booking only, when the couple marked it as done and the booking is cancelled after that |

### Release to the vendor

- Normal: an admin can release from the day after `booking.wedding_date`.
- Early: only in the last 7 days before the wedding, for vendors registered for more than 3 months with at least
  5 bookings that are `COMPLETED` and have no complaints. Other bookings don't count. Support tickets aren't linked
  to a booking today (F26), so the admin checks the complaints.
- Not possible for refundable fees (G2).
- Never while the payment is `DISPUTED` or has a release hold.
- Every release first asks PayHere if the payment is still fine (section 5).

## 9. What the couple's payments page shows

| Status | Text | Button |
|---|---|---|
| DUE | Pay by {date} to confirm your booking | Pay booking fee |
| PENDING | We're checking your payment | None at first. After 15 minutes, Try again |
| FAILED | Payment didn't go through, so your booking isn't confirmed yet | Try again |
| NEEDS_REVIEW | We're checking the amount you paid. Please don't pay again | Support |
| HELD | Paid. Your booking is confirmed | None |
| HELD, booking cancelled | You cancelled. This fee isn't refundable and goes to the vendor after {date} | None |
| RELEASED | Paid to the vendor | None |
| REFUND_DUE | You'll get a full refund | None |
| REFUNDED | Refunded | None |
| EXPIRED | Not paid in time, so this booking expired | None |
| DISPUTED | Under review. Contact support | Support |
| CHARGED_BACK | Your bank returned this payment to you | None |

- Each item shows the vendor, package, wedding date and time, package price, booking fee, what is left to pay
  directly to the vendor, and **"Refundable if you cancel"** or **"Not refundable if you cancel"**.
- The refund text shows again before the couple cancels or clears the date and, after Sprint 4, before they go ahead
  with a date change.
- Empty state: "Nothing to pay yet. Accepted bookings will show here."
- After PayHere the couple returns to a result page, e.g. `/couple/payments/result?paymentId=41`.

### What the vendor sees when choosing

On the package form, under the refund option:

| Choice | Text |
|---|---|
| Refundable | Couples can cancel and get the full booking fee back until the day before the wedding. You then receive nothing, and the fee can't be released to you early. |
| Not refundable | If the couple cancels after paying, you receive the booking fee after the original wedding date. |
| Both | If you cancel a confirmed booking and an admin approves it, the couple always gets the full fee back. |

### Where the Figma screen differs

The layout of "CD/Payments" (node 3003:63714) can stay. Where its sample content says something else, follow this
document:

| Figma shows | Build instead |
|---|---|
| "You can only confirm bookings in the last month", with a 30 to 14 day window | No window. Show each booking's own pay-by date |
| "We take 10% of the package price" | The booking's own fee, 10 to 20%, set by the vendor |
| A "Balance" payment of LKR 200,000 | Booking fees only. The rest is paid directly to the vendor |
| The vendor is paid "immediately if you cancel" | After the original wedding date, and only if the fee isn't refundable |
| Filters and labels Hold, Released, Cancelled, Failed | The statuses above. A payment has no "Cancelled" status |
| A Receipt link and "Download statement" | Leave out. They aren't in this design |

## 10. PayHere

### Keys

KL owns the team's sandbox account and runs the full sandbox tests. The sandbox is separate from the live site and
never takes real money. PayHere has its own test cards.

The merchant ID and all secrets are only in KL's local `.env`. `.env.example` gets the names without values:

| Variable | Purpose |
|---|---|
| PAYHERE_MODE | `sandbox` or `live` |
| PAYHERE_MERCHANT_ID | Merchant ID |
| PAYHERE_MERCHANT_SECRET | For the hash and the signature. Never in the frontend |
| PAYHERE_APP_ID, PAYHERE_APP_SECRET | For the Retrieval API |
| PAYHERE_NOTIFY_URL | Our public notify address |

- Never put them on GitHub, in code, this document, screenshots, tickets or any chat.
- Without the keys the backend still starts in dev, and checkout answers `PAYMENTS_NOT_CONFIGURED`.
- `docker-compose.yml` must pass these variables to the backend. It's a shared file, so LP approves it.
- The merchant secret belongs to one approved domain. PayHere says approval can take up to 24 hours.

### Testing

- **Automated tests** send our own signed messages to the notify endpoint with a made-up secret. They need no
  account and no internet.
- **Full sandbox test:** PayHere can't reach localhost, so KL opens a temporary public link (a tunnel) to the local
  backend, only while testing.
- Must be tested: every worst case in section 5, a wrong signature, a wrong amount, two couples paying for the last
  place, morning plus evening plus full day, paying after a cancel or an expiry, the pay-by date and the day after
  it, clearing the date with and without `confirmCancelBookings`, a new date or time with a `CONFIRMED` booking (409),
  the daily job completing a booking whose task is already done, and two bookings of one package ending at the same
  moment.
- After Sprint 4 also: a date change where a place disappears before the couple goes ahead.

### Limits

From PayHere's site on 24 Dec 2026. Check them again before a real launch.

| Plan | Monthly price | Charge per payment | Highest payment | Payments per month |
|---|---|---|---|---|
| Lite | Free | 3.30% | LKR 50,000 | LKR 200,000 |
| Plus | LKR 3,990 | 2.99% | LKR 250,000 | LKR 3,000,000 |
| Premium | LKR 9,990 | 2.69% | LKR 1,000,000 | No limit |

- A hall for LKR 800,000 with a 10% fee is LKR 80,000, which is already over the Lite limit.
- Some cards cost 0.5% more, and foreign currency 1% more.
- Some payment methods that aren't cards can't be refunded through PayHere. An admin then pays the couple back
  another way.
- The live Retrieval API also needs our server's IP address approved by PayHere.

### Not confirmed in PayHere's official documentation

Checked on 24 Dec 2026. Their general FAQ pages didn't open (404), so it may say more.

| # | What we couldn't confirm | How the design stays safe |
|---|---|---|
| P1 | If the notify message is sent again when our server is down, and which HTTP answer PayHere expects | We expect that it never is, and ask the Retrieval API ourselves |
| P2 | If one payment can send several messages, or in another order | We expect both. Section 5 lists every case |
| P3 | How long a checkout page or a pending payment stays valid | A payment that arrives too late is refunded |
| P4 | If the paid amount can ever differ from the amount we sent | `NEEDS_REVIEW` |
| P5 | When a chargeback message is sent, if we hear about the result, and if it costs extra | We ask PayHere before every release and refund. An admin checks PayHere and records the result |
| P6 | If PayHere gives us its charge back when we refund. It does say the customer gets the full amount | We expect that it doesn't, so the platform pays the charge on every refund |
| P7 | Until when a payment can be refunded. This matters for weddings a year away | We expect a limit. If PayHere refuses, the admin pays the couple back another way and then marks it `REFUNDED` |
| P8 | If partial refunds are possible. Two of their pages say different things | We only refund in full |
| P9 | If our model is allowed: collecting for other businesses and keeping the money for months | Not solved. LP should ask PayHere before a real launch |

## 11. Decisions for special cases

All decided by LP on 24 Dec 2026.

### Payments

**F20. Wrong amount paid.** The payment becomes `NEEDS_REVIEW` and the couple can't start another one. The only
admin outcome is a full refund of what was received (`REFUND_DUE`). The couple can pay again once the refund is
marked `REFUNDED`, and gets at least 3 new days:

```text
new pay_by = the later of the old pay_by and (refund date + 3 days), but never later than the wedding date
```

The booking doesn't expire while the review or the refund is open. If that takes until after the wedding day, it
expires the day after.

**F21. Two couples pay for the last place.** The payment processed first wins. The second couple's booking is
`CANCELLED` by `SYSTEM`, their payment is `REFUND_DUE` in full, also when the package is not refundable, and they
get an email. Their task is free for another vendor.

**F22. A payment arrives after the booking was cancelled or expired.** Always a full refund. The booking never
comes back, even if there is still a place, because the vendor may have planned without it. The couple can send a
new request.

**F23. DISPUTED.** While the dispute is open, the booking stays as it is and the fee can't be released or refunded.
An admin checks the case in PayHere and records the result:

| Case | Won, we keep the money | Lost, the bank took it back |
|---|---|---|
| Fee still held, before the wedding day | Back to `HELD` | `CHARGED_BACK`. The `CONFIRMED` booking becomes `CANCELLED` by `SYSTEM` and the place is free |
| Fee already released, before the wedding day (early release) | Back to `RELEASED` | `CHARGED_BACK`. The booking is cancelled the same way. The admin asks the vendor for the money back |
| Fee still held, wedding is over | Back to `HELD`, and it can be released | `CHARGED_BACK`. The booking stays, but there is no fee left to release to the vendor |
| Fee already released, wedding is over | Back to `RELEASED` | `CHARGED_BACK`. The booking stays. The admin asks the vendor for the money back |

- "The wedding is over" starts on the wedding day. A `COMPLETED` booking always stays `COMPLETED`, and a booking that
  is still `CONFIRMED` then becomes `COMPLETED` as usual.
- `released_at` stays filled after `CHARGED_BACK`, so the admin list shows which fees must come back from a vendor.
  Getting that money back happens outside the platform.
- If a refund became due during the dispute, a won dispute goes to `REFUND_DUE` instead.
- If the couple was already refunded and the dispute is lost, they got the money twice. The payment is
  `CHARGED_BACK`, `refunded_at` stays filled, and the admin contacts the couple.

**F24. Requests the vendor hasn't answered when the deadline passes.** They stay `PENDING`, because the couple gets
3 days to pay anyway if the vendor still accepts. They become `EXPIRED` the day after the wedding date. The couple
can cancel them at any time.

**F25. Reminders.** One email when the vendor accepts (with the pay-by date), one 3 days before the pay-by date, one
on the day before it, and one when the booking expired.

- If two of these fall on the same day for a booking, only one is sent. The accept email counts too, and it already
  has the pay-by date. `booking.last_payment_email_on` remembers the day.
- The daily job sends a couple one email with all their bookings, not one email per booking.
- No reminder while the couple can't pay, for example during a review.

**F26. Does an open complaint stop the release?** Yes. Support tickets aren't linked to a booking today, so it can't
be automatic. The admin's release screen warns when that couple has an open complaint, and the admin can set a
release hold on the payment. A payment with a hold can't be released.

**F27. Where the vendor sees fees.** A "Booking fees" part on the vendor's bookings page: couple, package, wedding
date, fee, PayHere's charge, what they will receive, the earliest release date, and Held, Released, Refunded to the
couple or Under review. Details of a dispute are not shown.

### Date change

**F28. The place is gone when the couple goes ahead.** Change nothing, show the new result, and let the couple
decide again. They get at least one more day to decide, but never on or after the wedding day.

**F29. The wedding is close, or the couple never decides.** Everything must be finished before the wedding, and that
means the earlier of the old and the new date:

- Answer by: 7 days, but at the latest 2 days before the earlier date.
- Decide by: 3 days after the answers are in, but at the latest 1 day before the earlier date. After that the request
  closes as `NOT_DECIDED` and nothing changes.
- So the earlier date must be at least 3 days away. If it's closer, the answer is 409 `DATE_CHANGE_TOO_LATE`, and the
  couple contacts support.

**F30. One open request at a time.** Yes. The couple can withdraw it any time before going ahead, and nothing changes.
New booking requests wait until it is finished (409 `DATE_CHANGE_OPEN`), because a vendor would be asked about a date
that may change in a few days. Paying an accepted booking is still allowed, or the couple could lose their 3 days.
The vendor they paid is then added to the request and asked too, with their own answer time. The couple can't go
ahead before that (section 7).

**F31. Bookings that aren't paid yet.** They go back to `PENDING` with the new date, only when the
couple goes ahead. After the vendor accepts again, the pay-by date is worked out again. Until then they can be paid
for the old date.

### General

**G1. Values for packages that exist already.** 14 days and not refundable. The vendor can change them later. That
counts as a package edit (2 per month), and a locked package can't be changed.

**G2. Early release of a refundable fee.** Not allowed. Otherwise the couple can cancel and get a refund when the
vendor already has the money.

**G3. Until when can a couple cancel a paid booking?** Until the day before the wedding. After that they use a
complaint. The package form tells the vendor this clearly when they choose "refundable" (section 9).

**G4. Who owns the sandbox account?** KL. The merchant ID and the secrets are only in KL's local `.env`.

## 12. Not part of this design

The vendor Pro subscription, automatic payouts and refunds, saved cards, receipts, and paying the rest of the package
price through the platform.

## 13. Sources

- Checkout, hash and notify URL: https://support.payhere.lk/api-&-mobile-sdk/checkout-api
- Retrieval API: https://support.payhere.lk/api-&-mobile-sdk/retrieval-api
- Refunds: https://support.payhere.lk/refund-process and https://support.payhere.lk/api-&-mobile-sdk/refund-api
- Card holds: https://support.payhere.lk/hold-on-card
- Sandbox: https://support.payhere.lk/sandbox-and-testing
- Plans and charges: https://www.payhere.lk/fees/ and https://support.payhere.lk/limits-and-fees
- Our docs: vendor-package-model.md, task-model.md, `V202612231300__booking_create_table.sql`
