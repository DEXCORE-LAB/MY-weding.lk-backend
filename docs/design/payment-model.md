# Advance payment design with PayHere (SMW-132)

How a couple pays the booking fee (the advance) through PayHere, and how that confirms a booking.
Design only, no code. The payments backend is planned for Sprint 4. The payments page shell (SMW-136)
follows section 8.

Written by KL. **Status: draft.** To be reviewed by SN (booking statuses) and approved by LP.
Section 11 lists what still needs a decision. Until then, the suggestions there are not team rules.

## 1. Rules this design follows

From PROJECT-KNOWLEDGE.md and the booking module (SMW-133):

- The booking fee is 10 to 20% of the package price. The booking already stores its own copy in
  `booking.booking_fee`, so payment never calculates the price again.
- The platform collects only the booking fee. The couple pays the rest directly to the vendor.
- The fee can be paid from 30 to 14 days before the wedding. Unpaid bookings then expire.
- An accepted but unpaid booking doesn't block the vendor's date. The first couple to pay confirms it.
- The fee is held until after the wedding, then an admin releases it to the vendor.
- PayHere's charge comes out of the vendor's advance, not out of the couple's pocket.
- Releases and refunds are simulated: an admin marks them as done, no money moves automatically.
- We never see or store card details.

**"Held" is our own status.** PayHere has no feature for holding money until a wedding. Its card hold
lasts only 7 days. PayHere settles the money to the platform's bank account after about 2 days, and we
record that it still belongs to the couple's booking.

## 2. From accepted to paid, step by step

```mermaid
sequenceDiagram
    actor Couple
    participant Web as Our frontend
    participant API as Our backend
    participant PH as PayHere
    Note over API: Vendor accepts, booking is ACCEPTED
    Couple->>Web: Pay booking fee
    Web->>API: POST /couple/payments/checkout
    API->>API: Check the booking and dates, save payment (PENDING)
    API-->>Web: Form fields + hash
    Web->>PH: Post the form, browser leaves our site
    Couple->>PH: Pays on PayHere's page
    PH->>API: POST notify URL (signed)
    API->>API: Verify, payment HELD, booking CONFIRMED
    PH-->>Web: Browser goes to the return URL
    Web->>API: GET /couple/payments/{id} until it has a result
    API-->>Web: HELD, show "Booking confirmed"
```

1. The vendor accepts. The booking is `ACCEPTED` and the task is `AWAITING_PAYMENT` (works today).
2. The booking shows on the Payments page. Before day 30 it says when payment opens.
3. From day 30 the couple can press **Pay booking fee**. They enter first name, last name, address and
   city, because PayHere requires them.
4. The backend locks the booking and checks it (section 7). It saves a new `payment` row as `PENDING`
   and returns the form fields with the hash.
5. The browser posts the form to PayHere, and the couple pays there.
6. PayHere calls our notify URL. The backend verifies the message (section 5).
7. In one transaction: the payment becomes `HELD`, the booking `CONFIRMED`, the task `CONFIRMED`, and the
   package is locked.
8. In the same transaction, other couples' open bookings for that vendor and date are cancelled and their
   tasks go back to `NO_VENDOR`. This is the "another couple paid first" move in task-model.md.
9. The couple comes back to our site. The page asks our backend for the result. It never decides from the
   URL, because PayHere sends no status to the return URL and anyone can type that address.

### The payment window

Days left = wedding date minus today, using the date in Sri Lanka (like bookings already do).

| Days left | What happens |
|---|---|
| More than 30 | Not open yet. Show the opening date |
| 30 to 14 | Open, both days included |
| Less than 14 | Closed. An unpaid booking expires |

Example: for a wedding on 20 Feb 2027, payment opens on 21 Jan, the last day to pay is 6 Feb, and the
booking expires on 7 Feb.

A daily job at 01:00 Sri Lanka time expires unpaid bookings. The hour after midnight gives a payment that
was started on the last evening time to finish. The checkout also checks the date itself, so a late job
never lets anyone pay late. The project has no scheduled jobs yet, so this will be the first one.

## 3. Payment statuses

One booking can have several payment rows, one for each time the couple goes to PayHere.

**Stored in the `payment` table:**

| Status | Meaning |
|---|---|
| PENDING | The couple was sent to PayHere, no final answer yet |
| FAILED | The payment failed or the couple cancelled it on PayHere. They can try again |
| HELD | Paid. The money is kept until after the wedding |
| RELEASED | An admin marked it as paid out to the vendor |
| REFUND_DUE | We received money that must go back to the couple |
| REFUNDED | An admin marked the refund as done |
| DISPUTED | The couple's bank took the money back (chargeback). An admin decides |

**Only shown, never stored.** They are worked out from the booking and today's date, so they can't get
out of step:

| Status | When |
|---|---|
| NOT_YET_OPEN | Booking `ACCEPTED`, more than 30 days left |
| DUE | Booking `ACCEPTED`, 30 to 14 days left |
| EXPIRED | Never paid, and the window has closed |

PENDING, REFUND_DUE and DISPUTED are new. The other names are the ones already suggested in the backend
notes.

**Allowed moves:**

| From | To | Trigger |
|---|---|---|
| PENDING | HELD | Verified success, and the booking can be confirmed |
| PENDING | FAILED | Verified failure or cancel, or no payment found after 24 hours |
| PENDING | REFUND_DUE | Verified success, but the booking can't be confirmed any more (section 6) |
| FAILED | HELD or REFUND_DUE | The success message arrives after a failed one for the same order |
| HELD | RELEASED | Admin, after the wedding date |
| HELD | REFUND_DUE | Admin approves the vendor's cancellation |
| REFUND_DUE | REFUNDED | Admin marks the refund as done |
| HELD or RELEASED | DISPUTED | PayHere reports a chargeback |

Every other move is refused. A late "failed" message can never undo `HELD`.

## 4. How payment maps to booking and task

| Situation | Payment | Booking | Task |
|---|---|---|---|
| Accepted, too early to pay | NOT_YET_OPEN (shown) | ACCEPTED | AWAITING_PAYMENT |
| Accepted, can pay now | DUE (shown) | ACCEPTED | AWAITING_PAYMENT |
| On PayHere's page | PENDING | ACCEPTED | AWAITING_PAYMENT |
| Payment failed | FAILED | ACCEPTED | AWAITING_PAYMENT |
| Paid | HELD | CONFIRMED | CONFIRMED |
| Not paid in time | EXPIRED (shown) | EXPIRED (new) | NO_VENDOR |
| Another couple paid first | none | CANCELLED, by SYSTEM (new) | NO_VENDOR |
| Money arrived too late | REFUND_DUE, then REFUNDED | Unchanged | Unchanged |
| Couple cancels after paying | HELD, then RELEASED | CANCELLED, by COUPLE | CANCELLED |
| Admin approves the vendor's cancellation | REFUND_DUE, then REFUNDED | CANCELLED, by VENDOR | CANCELLED |
| Couple changes the date after paying | HELD, released after the old date | CANCELLED, by COUPLE | CANCELLED |
| Wedding is over | HELD, then RELEASED | COMPLETED | COMPLETED |

`CONFIRMED` is set only by a verified payment. No endpoint lets a couple, vendor or admin set it.

### What the booking module needs (SN)

These don't exist today:

1. A booking status `EXPIRED`, added to the enum and to `chk_booking_status`.
2. `SYSTEM` as a value for `cancelled_by`. Today only COUPLE and VENDOR are allowed.
3. A database rule for one confirmed booking per vendor and date (section 6).
4. A service method for payment to call, e.g. `confirmPaid(bookingId)`. Payment never touches the booking
   table directly.
5. No new request and no accept with less than 14 days left. task-model.md already says this for new
   requests, but the code only checks that the date hasn't passed. The exception for an admin-approved
   vendor cancellation is still needed.
6. The wedding date listener must also handle `CONFIRMED` bookings. Today it moves only `PENDING` and
   `ACCEPTED` ones.
7. Something that moves a booking from `CONFIRMED` to `COMPLETED` on or after the wedding date. The status
   exists, but no code sets it. Releasing the money doesn't wait for it, only for the wedding date.

Two other small additions: `TaskService` needs a move to `CONFIRMED` (N), and the vendor module needs a
method that sets `vendor_package.locked` (SN). The column exists, but nothing sets it yet.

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
| 5 | Amount and currency are the ones we saved | 200, payment not confirmed, log an error |
| 6 | This message wasn't handled before | 200, nothing changes |

The signature:

```text
md5sig = UPPER(MD5(merchant_id + order_id + payhere_amount + payhere_currency + status_code
                   + UPPER(MD5(merchant_secret))))
```

- Use the text exactly as PayHere sent it. Turning the amount into a number first can change the result.
- Compare in constant time (`MessageDigest.isEqual`).
- MD5 is PayHere's choice and we can't change it. That's why checks 4 and 5 matter too.

### What each status code does

| `status_code` | Meaning | Payment |
|---|---|---|
| 2 | Success | HELD or REFUND_DUE |
| 0 | Pending | Stays PENDING |
| -1 | Cancelled by the customer | FAILED |
| -2 | Failed | FAILED |
| -3 | Chargeback | DISPUTED |

### If the notify message never arrives

PayHere's documentation doesn't say whether it sends the message again, so we can't rely on that. For
payments still `PENDING` after 15 minutes, a job asks PayHere's Retrieval API by `order_id`. It uses the
same amount, currency and booking checks as the notify URL. If PayHere has no payment after 24 hours, the
row becomes `FAILED`.

The Retrieval API needs its own key (App ID and App Secret). PayHere allows 20 calls in 10 seconds.

### What we never store or log

PayHere also sends the card holder's name, the masked card number and the expiry date. We ignore them.
Logs contain only our booking id and payment id.

## 6. Problem cases

| Case | What happens |
|---|---|
| Same message arrives twice | The second one changes nothing and gets 200 |
| Two couples pay for the same vendor and date | The first one processed is confirmed. The other gets `REFUND_DUE` for the full amount |
| Couple pays twice (two tabs) | The first payment is `HELD`, the second is `REFUND_DUE` |
| Booking cancelled or expired while the couple was on PayHere | `REFUND_DUE` |
| Wedding date changed while the couple was on PayHere | `REFUND_DUE`. The payment keeps the date it was made for, so it can't confirm the new one |
| Couple closes the browser after paying | Still confirmed, because the notify URL doesn't need the browser |
| Couple is back before the notify message | The page says "We're checking your payment" and asks again |
| Someone opens the return URL without paying | Nothing changes |
| Someone sends a fake notify message | The signature check refuses it |

**Making "first to pay" safe.** Two notify messages can arrive at the same moment:

- Payment asks booking to lock every open booking for that vendor and date in one query, in id order. The
  second message then waits for the first.
- A unique key on vendor, wedding date and a generated `confirmed_flag` is the backup. It works like the
  `active_flag` already in the booking table.
- If the key or a database deadlock stops a transaction, it rolls back and runs again in a new one. This
  time it sees the confirmed booking and saves `REFUND_DUE`.

The couple should see on the Payments page, before they pay, that another couple can still confirm the
date first and that they then get a full refund.

## 7. Planned API and table

Sprint 4. Nothing here exists yet.

### Endpoints

| Method and path | Who | Purpose |
|---|---|---|
| `GET /api/v1/couple/payments` | Couple | One item per accepted or paid booking, with its status and dates |
| `POST /api/v1/couple/payments/checkout` | Couple | Start a payment |
| `GET /api/v1/couple/payments/{id}` | Couple | One payment, for the return page |
| `POST /api/v1/payments/payhere/notify` | PayHere | Section 5 |
| `GET /api/v1/admin/payments?status=&page=&size=` | Admin | List for payouts and refunds |
| `POST /api/v1/admin/payments/{id}/release` | Admin | HELD to RELEASED |
| `POST /api/v1/admin/payments/{id}/refund` | Admin | REFUND_DUE to REFUNDED |

**Checkout.** Body: `{"bookingId": 12}`. Answer 201:

```json
{"paymentId": 41,
 "actionUrl": "https://sandbox.payhere.lk/pay/checkout",
 "fields": {"merchant_id": "...", "order_id": "...", "items": "Booking fee for booking 12",
            "currency": "LKR", "amount": "80000.00", "hash": "...",
            "return_url": "...", "cancel_url": "...", "notify_url": "...",
            "email": "...", "phone": "...", "country": "Sri Lanka"}}
```

- The frontend adds first name, last name, address and city to the form and posts it straight to PayHere.
  They aren't part of the hash, so they never need to reach our backend.
- The amount always comes from the booking, never from the request. It has 2 decimals and no commas.
- The hash is made only in the backend, because it needs the merchant secret:
  `UPPER(MD5(merchant_id + order_id + amount + currency + UPPER(MD5(merchant_secret))))`
- Every try gets a new random `order_id`. PayHere doesn't check that order ids are unique.

| Answer | Code | When |
|---|---|---|
| 404 | | Booking not found, or another couple's |
| 409 | BOOKING_NOT_PAYABLE | The booking isn't `ACCEPTED` |
| 409 | PAYMENT_NOT_OPEN | More than 30 days left |
| 409 | PAYMENT_WINDOW_CLOSED | Less than 14 days left |
| 409 | VENDOR_DATE_TAKEN | The vendor has a confirmed booking on that date |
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
| wedding_date | DATE | The date this payment was made for |
| status | VARCHAR(20) | Section 3, stored statuses only |
| payhere_status_code | SMALLINT | The last code, so the page can say "cancelled" or "failed" |
| payhere_fee | DECIMAL(12,2) | Null until known |
| paid_at, released_at, refunded_at | DATETIME(6) | |
| handled_by_user_id | BIGINT | The admin who released or refunded it |
| created_at, updated_at | DATETIME(6) | |

- `order_id` is not unique on purpose. If PayHere takes two payments for one order, the second one gets
  its own row as `REFUND_DUE`.
- The vendor receives `amount - payhere_fee`. The notify message doesn't contain the fee. The Retrieval
  API does, so it's filled from there.
- Refunds are always the full amount.

### Which module does what

Payment calls `BookingService`, and booking calls `TaskService`, all in one MySQL transaction. Email and
in-app notifications go out after the commit through an event, so a failed email never undoes a payment.

This differs from the backend notes and task-model.md, which plan an after-commit event for payment to
task and booking too. See decision 5 in section 11.

### Release to the vendor

- Normal: an admin can release from the day after the wedding date saved on the payment.
- Early: only in the last 7 days before the wedding, for vendors registered for more than 3 months with
  at least 5 successful bookings. This can come after the first version.

## 8. What the payments page shows (SMW-136, N)

The shell has a layout and an empty state only: no made-up payments, and no sidebar link until the
backend exists.

| Status | Text | Button |
|---|---|---|
| NOT_YET_OPEN | Payment opens on {date} | None |
| DUE | Pay by {date} to confirm your booking | Pay booking fee |
| PENDING | We're checking your payment | None at first. After 15 minutes, Try again |
| FAILED | Payment didn't go through, so your booking isn't confirmed yet | Try again |
| HELD | Paid. Your booking is confirmed | None |
| RELEASED | Paid to the vendor | None |
| REFUND_DUE | You'll get a full refund | None |
| REFUNDED | Refunded | None |
| EXPIRED | Not paid in time, so this booking expired | None |
| DISPUTED | Under review. Contact support | Support |

- Each item shows the vendor, package, wedding date, package price, booking fee and what is left to pay
  directly to the vendor.
- Empty state: "No payments yet. Accepted bookings will show here."
- Later, not in the shell: a return page, e.g. `/couple/payments/result?paymentId=41`.

### Where the Figma screen differs

The layout of "CD/Payments" (node 3003:63714) can stay. When building the page, follow the rules in this
document where the sample content says something else:

| Figma shows | Build instead |
|---|---|
| "We take 10% of the package price" | The booking's own fee, 10 to 20%, set by the vendor |
| A "Balance" payment of LKR 200,000 | Booking fees only. The rest is paid directly to the vendor |
| The vendor is paid "immediately if you cancel" | Depends on decision 6 in section 11 |
| Filters and labels Hold, Released, Cancelled, Failed | The statuses above. A payment has no "Cancelled" status |
| A Receipt link on every payment | Leave out. Receipts aren't in this design |

## 9. Sandbox account and keys

**Owner (suggested): KL creates one team sandbox account** at `sandbox.payhere.lk` and keeps the login.
SN and LP get the keys privately if they need to test payments. The sandbox is separate from the live
site and never takes real money. PayHere has its own test cards.

Keys live in `.env` only. `.env.example` gets the names without values:

| Variable | Purpose |
|---|---|
| PAYHERE_MODE | `sandbox` or `live` |
| PAYHERE_MERCHANT_ID | Merchant ID |
| PAYHERE_MERCHANT_SECRET | For the hash and the signature. Never in the frontend |
| PAYHERE_APP_ID, PAYHERE_APP_SECRET | For the Retrieval API |
| PAYHERE_NOTIFY_URL | Our public notify address |

- Never put keys in code, commits, this document, screenshots, Jira or group chats.
- Without the keys the backend still starts in dev, and checkout answers `PAYMENTS_NOT_CONFIGURED`.
  Teammates who don't work on payments need no setup.
- `docker-compose.yml` must pass these variables to the backend. It's a shared file, so LP approves it.
- The merchant secret belongs to one approved domain. PayHere says approval can take up to 24 hours.

### Testing

- **Automated tests** send our own signed messages to the notify endpoint with a made-up secret. They
  need no account and no internet.
- **Full sandbox test:** PayHere can't reach localhost, so one developer opens a temporary public link
  (a tunnel) to the local backend, only while testing.
- Must be tested: a wrong signature, a wrong amount, the same message twice, two couples paying together,
  paying after a cancel, and days 31, 30, 14 and 13.

## 10. PayHere limits to know before going live

From PayHere's site on 24 Dec 2026. Check them again before a real launch.

| Plan | Monthly | Charge per payment | Highest payment | Monthly total |
|---|---|---|---|---|
| Lite | Free | 3.30% | LKR 50,000 | LKR 200,000 |
| Plus | LKR 3,990 | 2.99% | LKR 250,000 | LKR 3,000,000 |
| Premium | LKR 9,990 | 2.69% | LKR 1,000,000 | No limit |

- A hall for LKR 800,000 with a 10% fee is LKR 80,000, which is already over the Lite limit.
- PayHere's pages don't mention marketplaces, paying other businesses or holding money for them. Before a
  real launch, LP should ask PayHere whether our model is allowed.
- PayHere's pages disagree about partial refunds. It doesn't affect us, because we only refund in full.

## 11. Decisions needed

| # | Question | Suggestion | Who |
|---|---|---|---|
| 1 | Is day 14 the last day to pay, or already too late? | Last day to pay, expires on day 13. The Figma screen says the same | LP |
| 2 | Add `EXPIRED` to booking, or use `CANCELLED`? | Add `EXPIRED`, so the couple sees why | SN, LP |
| 3 | When a date is taken, cancel other couples' `PENDING` requests too? | Yes, together with the `ACCEPTED` ones | SN, LP |
| 4 | Can one couple confirm two packages from the same vendor for the same date? | No in the first version. One confirmed booking per vendor and date | SN, LP |
| 5 | Update payment, booking and task in one transaction, or by event? | One transaction. Otherwise a payment could be saved while the booking stays unconfirmed | LP, SN, N |
| 6 | When does the vendor get the fee if the couple cancels after paying? | After the original wedding date, like the others. The Figma screen says immediately | LP |
| 7 | What happens to the booking after a chargeback? | It stays `CONFIRMED` until an admin decides | LP |
| 8 | Who owns the sandbox account? | KL | LP |

## 12. Not part of this design

The vendor Pro subscription, automatic payouts and refunds, saved cards, and paying the rest of the
package price through the platform.

## 13. Sources

- Checkout, hash and notify URL: https://support.payhere.lk/api-&-mobile-sdk/checkout-api
- Retrieval API: https://support.payhere.lk/api-&-mobile-sdk/retrieval-api
- Refunds: https://support.payhere.lk/refund-process
- Card holds: https://support.payhere.lk/hold-on-card
- Sandbox: https://support.payhere.lk/sandbox-and-testing
- Plans and charges: https://www.payhere.lk/fees/
- Our docs: vendor-package-model.md, task-model.md, `V202612231300__booking_create_table.sql`
