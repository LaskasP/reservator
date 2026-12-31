# ADR-0008: Coordinate reservation writes by the rules they protect

- Status: Accepted for the target MVP, starting in slice 5
- Date: 2026-12-30
- Extends [ADR-0005](0005-use-resource-row-locks.md)

## Context

Two customers can race for the same resource. One customer can also race for two different resources in the same organization. Locking a resource solves only the first race. A retry key identifies one intended command, so the customer can still submit two different keys. A venue block adds another race if a resource joins the venue while its resources are being enumerated.

## Decision

One reservation feature service owns the database transaction. Participating catalog calls join it. Use PostgreSQL's read committed isolation and acquire only the locks the operation needs, in this order.

1. **Command.** Resolve tenant and actor, authorize the operation and validate request shape. For booking POSTs, claim the unique actor, organization, operation and key in the transaction. Concurrent retries wait for the outcome. Replay a matching committed result before checking mutable state. A changed fingerprint gives `409 IDEMPOTENCY_KEY_REUSED`. Rollback releases the claim.
2. **Customer.** For a new customer hold, lock a reservation-owned row keyed by organization and internal customer ID. Insert it on first use with a conflict-safe insert, then lock it for update. Keep this row for reuse. A query for an existing hold alone cannot lock an absent row. This row holds no booking state.
3. **Venue.** Venue-wide blocks and time-zone corrections lock the venue before enumerating **all** its resources, including inactive ones with future bookings. Creating a resource in that venue takes the same venue lock. Ordinary single-resource bookings skip this step. Persist a venue block against the venue so it covers later additions.
4. **Resource.** Lock each affected physical resource through catalog in ascending database ID order. Lock before reading mutable booking facts. Recheck organization, venue, eligibility, policy and conflicts under the lock for new bookings. Resource schedule, configuration and activation changes take the same resource lock once booking writes exist. A shared schedule edit locks affected resources in the same order, coordinating assignment changes with the existing admin setup lock.
5. **Reservation.** For a transition, reload the reservation under its resource lock and check authorization, state and deadlines. Cleanup uses the same protocol as interactive transitions. Only creation can add a hold, so releasing an existing hold needs no customer lock.

Take one decision time from the injected clock after waiting for locks. A hold counts only while `status = HELD` and `holdExpiresAt > now`. Check the customer's organization-wide limit and the resource's blocking intervals at this time. Store the generated outcome, history, applicable audit evidence and retry result in the same transaction. Avoid reusing stale managed entities from preliminary ID lookups.

## Consequences

Different customers can book unrelated resources independently. Admin setup may acquire its existing organization lock first. Customer booking never needs that organization-wide lock. A queue keyed by resource would still need coordination for the customer limit and venue operations. PostgreSQL already provides the transaction these rules require.

Verify with independent PostgreSQL transactions. Race different customers on one resource, one customer on two resources, simultaneous retries, a transition against expiry, and a venue block against a booking and resource creation. Check that rollback permits a safe retry and delayed cleanup leaves expired intervals free.
