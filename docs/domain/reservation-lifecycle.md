# Reservation Lifecycle

## Status model

The reservation lifecycle statuses are:

- `HELD`
- `PENDING_APPROVAL`
- `CONFIRMED`
- `REJECTED`
- `CANCELLED`
- `EXPIRED`

The legacy `BOOKED` status is removed.

```mermaid
stateDiagram-v2
    [*] --> HELD: customer hold
    HELD --> CONFIRMED: complete in AUTO_CONFIRM mode
    HELD --> PENDING_APPROVAL: complete in MANUAL_APPROVAL mode
    HELD --> EXPIRED: hold deadline passes
    PENDING_APPROVAL --> CONFIRMED: staff approves
    PENDING_APPROVAL --> REJECTED: staff rejects
    PENDING_APPROVAL --> REJECTED: approval timeout
    HELD --> CANCELLED: customer or staff cancels
    PENDING_APPROVAL --> CANCELLED: customer or staff cancels
    CONFIRMED --> CANCELLED: customer or staff cancels
    [*] --> CONFIRMED: privileged direct booking
```

`REJECTED`, `CANCELLED`, and `EXPIRED` are terminal. Repeating a command with the same idempotency key returns its original result.

## Actors and transitions

| Command | From | To | Allowed actor | Notes |
|---|---|---|---|---|
| Create hold | none | `HELD` | Customer | One active hold per customer per organization. |
| Complete | `HELD` | `CONFIRMED` | Owner/application flow | Automatic confirmation mode. |
| Complete | `HELD` | `PENDING_APPROVAL` | Owner/application flow | Manual approval mode. |
| Approve | `PENDING_APPROVAL` | `CONFIRMED` | Staff/Admin | Requires idempotency key. |
| Reject | `PENDING_APPROVAL` | `REJECTED` | Staff/Admin | Requires structured reason. |
| Cancel | active status | `CANCELLED` | Owner before cutoff, Staff/Admin at any time | Privileged post-start corrections require a reason; refund consequences remain outside reservation. |
| Direct booking | none | `CONFIRMED` | Staff/Admin | May target a user or guest; no hold or approval. |

## Concurrent commands

A reservation keeps the same row from the first hold through the final transition. New holds lock a guard row for the customer and organization, even across different venues and resources. Two simultaneous requests using different keys for different resources in one organization yield one hold and one `409 HOLD_LIMIT_EXCEEDED`. Across organizations each request may succeed.

The physical resource lock protects occupancy across all sports. After waiting, read the current state and evaluate deadlines using a single decision time. At the exact expiry instant the hold is free and completion fails. Delayed cleanup must never overwrite a committed transition. [Write protocol](../adr/0008-coordinate-reservation-writes.md)

## Reservation ownership

Reservations store:

- `reservedForType`: `USER` or `GUEST`
- `reservedForId`: opaque internal user ID or external guest ID
- `createdByUserId`: authenticated actor

Customer commands derive the owner from authentication. Only staff/admins may supply another registered user or guest reference.

## Privileged booking rules

Staff/admin direct bookings may bypass hold, approval, minimum notice, maximum advance window, and customer cancellation cutoff. They may not bypass activation, allowed sport/duration, schedules, blocks, overlap protection, or the prohibition on booking in the past.

## Policy outcomes are preserved

Organization policies apply to new holds. Store derived outcomes on each reservation:

- confirmation mode
- `holdExpiresAt`
- `approvalDeadline`
- `cancellationDeadline`
- venue zone ID used at creation
- blocking end instant including the post-booking buffer in effect at creation

Later policy changes are not retroactive.

Completion under manual approval uses the timeout captured at hold creation. The deadline is the earlier of completion plus timeout or one second before play. If no approval window remains, completion fails. At the deadline the customer sees REJECTED and cleanup records `APPROVAL_TIMEOUT`. At the exact customer cancellation cutoff, only staff can cancel.

## Expiration

Expiration is timestamp-driven:

- A held interval blocks only while `holdExpiresAt` is in the future.
- A pending approval blocks only until its approval deadline.
- Conflict queries apply deadlines directly, so delayed cleanup cannot keep a slot blocked.
- A background job eventually records `EXPIRED` or timeout rejection and appends transition history.

Use an injectable clock in application code and deterministic clocks in tests. Production queries that decide whether a row blocks should use a consistent database/application time strategy.

## Cancellation and rejection reasons

Staff rejection and cancellation accept `CUSTOMER_REQUEST`, `VENUE_CLOSED`, `MAINTENANCE` or `OTHER`. An optional private note is limited to 1,000 characters. The transition stores both values.

## Transition history

Never hard-delete reservations. Append a transition record with:

```text
reservationId
fromStatus
toStatus
reasonCode
note
changedBy
changedAt
correlationId
```

## Attendance outcome

Attendance is independent of lifecycle status:

- `UNRECORDED`
- `ATTENDED`
- `NO_SHOW`

At or after `endsAt`, staff and admins can record ATTENDED or NO_SHOW for a confirmed reservation. A correction requires a reason. The reservation stays CONFIRMED. Customers can see the outcome and staff can find past UNRECORDED visits using [operational filters](../api/http-api-contract.md#pagination-and-filtering).
