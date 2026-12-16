# Issue & Return Request Lifecycle

The system tracks a component request through an automated state machine, from
submission to final return. The source of truth is the `RequestStatus` enum in
`backend/src/utils/enums.ts` and the transition logic in
`backend/src/services/RequestService.ts` — this page documents it.

```mermaid
stateDiagram-v2
    [*] --> PENDING : Student creates a Request with Supervisor nomination (stock is reserved)

    PENDING --> REJECTED : Faculty or Admin disapproves Request (reservation released)
    PENDING --> APPROVED : Faculty Supervisor approves Request

    APPROVED --> ISSUED : Admin/LA hands over all components (reservation becomes the issue)
    APPROVED --> PARTIALLY_ISSUED : Admin/LA hands over some components (unissued remainder released)
    APPROVED --> REJECTED : Admin/LA rejects with a reason (reservation released)

    ISSUED --> RETURNED : Student returns all components & Admin/LA validates stock restock
    ISSUED --> PARTIALLY_RETURNED : Student returns some components (partial return)
    ISSUED --> EXPIRED : Return due date passed without return
    ISSUED --> REQUESTED_RENEW : Student requests extra time with reason

    PARTIALLY_ISSUED --> PARTIALLY_RETURNED : Student returns some of the issued components
    PARTIALLY_ISSUED --> EXPIRED : Return due date passed without return
    PARTIALLY_ISSUED --> REQUESTED_RENEW : Student requests extra time with reason

    PARTIALLY_RETURNED --> RETURNED : Student returns remaining components
    PARTIALLY_RETURNED --> EXPIRED : Return due date passed without return
    PARTIALLY_RETURNED --> REQUESTED_RENEW : Student requests extra time with reason

    REQUESTED_RENEW --> RENEWED : Faculty or Admin approves renewal request
    REQUESTED_RENEW --> ISSUED : Renewal rejected (original deadline stands)
    REQUESTED_RENEW --> PARTIALLY_ISSUED : Renewal rejected (partially issued deadline stands)
    REQUESTED_RENEW --> EXPIRED : Return due date passed without action

    RENEWED --> RETURNED : Student returns components after renewal
    RENEWED --> EXPIRED : Return due date passed without return

    EXPIRED --> RETURNED : Student returns an overdue request
    EXPIRED --> PARTIALLY_RETURNED : Student returns some overdue components

    REJECTED --> [*]
    RETURNED --> [*]
```

## Status reference

| Status | Meaning |
|---|---|
| `PENDING` | Submitted, waiting for the nominating faculty member to approve; the requested stock is already reserved |
| `APPROVED` | Approved, waiting for the lab to hand the items over; the stock stays reserved |
| `REJECTED` | Disapproved — terminal |
| `ISSUED` | All items handed over; `returnDueAt` is set 30 days ahead |
| `PARTIALLY_ISSUED` | Some items handed over; the unissued remainder was released back to stock and cannot be issued later |
| `PARTIALLY_RETURNED` | Some items returned, others still outstanding |
| `RETURNED` | All items returned and restocked — terminal |
| `EXPIRED` | The due date passed without a full return |
| `REQUESTED_RENEW` | The student asked for more time, with a reason |
| `RENEWED` | The renewal was approved; the due date moved forward by 30 days |

## Key behaviours

- **Lab scope** — every request belongs to one lab (`request.lab`, a snapshot
  taken at creation). A request may only contain items from that lab, so a
  cart spanning two labs is rejected with a 400. Admins can act on any
  request. An LA can list, read, approve, reject, issue, return and renew only
  requests in the labs assigned to them; other labs' requests return 404.
  Faculty and students are not lab-scoped.

- **Payment verification scope** — an LA's pending queue lists only payments
  whose allocated fines all belong to their assigned labs, and the payment
  admin endpoints plus proof access return 404 for any other lab's payment
  (including legacy payments with no lab-scoped allocations). Admins are not
  lab-scoped. A payment covering fines from several labs is visible only to an
  admin or to an LA assigned to every one of those labs.

- **Stock reservation** — creating a request deducts the requested quantity from
  `availableQuantity` straight away (`totalQuantity` is unchanged). The check
  and the deduction run in one transaction that locks the components
  `FOR UPDATE` in `id` order, so racing requests cannot oversubscribe stock.
  If any item is short, the whole request fails with a 400 and nothing is
  reserved. A request that lists the same component twice is rejected.
- **Stock release** — a reservation is given back to `availableQuantity` when
  the student retracts a `PENDING` request, when a `PENDING` request is
  rejected, when an `APPROVED` request is rejected, and for the unissued
  remainder of a partial issue. Each of these runs in a transaction that
  locks the request and verifies its current status first, so two actions on
  the same request cannot both succeed.
- **Rejecting an approved request** — only Admin or LA can move `APPROVED` to
  `REJECTED`, and they must give a non-empty `rejectionReason`. Students and
  faculty get a 403.
- **Return window** — `returnDueAt` is set 30 days after fulfilment
  (`REQUEST_RETURN_LIMIT_MS` in `backend/src/services/request-expiry.ts`).
- **Expiry sweep** — a background job runs hourly
  (`REQUEST_EXPIRY_SWEEP_INTERVAL_MS`) and marks overdue requests `EXPIRED`.
  It writes the outstanding quantity off the component stock in the same
  transaction, and records an `INVENTORY_ADJUST` audit entry per component.
- **Renewal** — a renewal extends the due date by another 30 days. The last
  renewal date and reason are kept on the request.
- **Renewal reminder** — a separate hourly sweep emails the student 7 days
  before the due date. `renewalReminderSentAt` guarantees it is sent only once
  per request.
- **Renewal chase** — `renewalRequestedAt` records when a renewal was asked
  for. If the nominating faculty member has not acted after 2 days (and again
  after 7), they are emailed. Nobody else is contacted.
- **Partial fulfilment** — every `RequestItem` tracks `quantity`,
  `fulfilledQuantity`, `returnedQuantity`, `consumedQuantity`, `lostQuantity`
  and `writtenOffQuantity`, so stock stays correct across partial issues,
  partial returns and expiry write-offs.
- **Return outcomes** — each `returnItems` entry may carry an `outcome` of
  `RETURNED` (default), `CONSUMED` or `LOST`. Only `RETURNED` restocks;
  `CONSUMED` and `LOST` reduce `Component.totalQuantity` and are tracked only,
  with no fine or payment effect. A request becomes `RETURNED` once every
  issued unit is returned, consumed or lost. Only Admin and LA can record them.
- **One-shot issue** — an issue is final. Whatever is not issued is released
  immediately, so a `PARTIALLY_ISSUED` request cannot be issued again (400),
  and issuing nothing at all is a 400 that leaves the reservation in place.
  An expiry after a partial issue writes off only what was actually issued.

## Notifications

Every request event also produces an in-app notification, stored in the
`Notification` table and shown in the client:

| Event | Notification type |
|---|---|
| Request submitted | `REQUEST_SUBMITTED` (to the faculty supervisor and to staff) |
| Request approved / rejected | `REQUEST_APPROVED`, `REQUEST_REJECTED` |
| Items issued / partially issued | `ISSUED`, `PARTIALLY_ISSUED` |
| Items returned / partially returned | `RETURNED`, `PARTIALLY_RETURNED` |
| Request expired | `REQUEST_EXPIRED` (to the student, the supervisor and staff) |
| Renewal requested / approved / rejected | `RENEWAL_REQUESTED`, `RENEWAL_APPROVED`, `RENEWAL_REJECTED` |

## Emails

Outbound **email** is optional and needs the SMTP variables to be configured
(see [troubleshooting](troubleshooting.md#email)). When it is set up, the
backend sends the following:

| Trigger | Recipient | Subject |
|---|---|---|
| 7 days before the return due date | the student | `Reminder: Return due for "<project>" on <date>` |
| A renewal request has been waiting 2 days | the nominating faculty member | `Action needed: renewal request for "<project>" is still pending` |
| … and still waiting after 7 days | the nominating faculty member | the same subject, one follow-up only |
| The request expired | the student, the nominating faculty member, and the admins plus the LAs assigned to the request's lab | `Your request "<project>" has expired` / `Request expired: "<project>"` / `Inventory write-off: "<project>"` |
| 1, 3, 7, 14 and 30 days overdue | the student | `Overdue: ₹N accrued on "<project>"` |

Every email is recorded in the `RequestEmail` table, which is also what
prevents a duplicate: a unique index over
`(requestId, recipientId, kind, variant)` makes a second identical email
impossible. The row is only written after a successful send, so a temporary
SMTP failure is retried by the next sweep.

Only the student is told about the late-return charge — the faculty and the
staff are told about the write-off, not about the money.

## Late return charge

- A request that is overdue by at least one day accrues **₹1 per day**, capped
  at **₹30** — one full return period. The accrued amount is kept on
  `Request.lateFeeAccrued` and exported in the requests CSV.
- The charge starts on the day after the return due date and stops when
  everything is back (`Request.returnedAt` is set).
- The student is emailed on a fixed ladder — day 1, 3, 7, 14 and 30 — rather
  than daily. A request therefore produces at most five charge emails, and
  each one quotes the total accrued so far.


