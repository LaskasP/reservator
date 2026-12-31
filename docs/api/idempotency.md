# Idempotency Contract

## Purpose

An idempotency key identifies one intended command rather than one network attempt. A client that loses a response can retry without creating a second hold, booking, approval, rejection, or block.

## Required operations

Every non-idempotent `POST` command requires:

```http
Idempotency-Key: <client-generated UUID>
```

This includes venue creation, hold creation, checkout completion, staff direct booking, resource/venue block creation, approval, rejection, cancellation, and attendance commands.

## Behavior

- First use claims the key and runs the command.
- Same scoped key plus identical payload returns the original status and result.
- Same scoped key plus different payload returns `409 IDEMPOTENCY_KEY_REUSED`.
- A new intended action uses a new key.
- Authentication, authorization, and domain overlap rules still apply.

Scope keys by authenticated actor, organization, operation, and key value. Store a canonical request fingerprint and original result in a separate idempotency table; a single column on `reservation` is insufficient.

Slice 1 implements this contract for venue creation. An identical retry returns the original venue with `201`; concurrent identical requests converge on that same venue; a changed payload returns `409 IDEMPOTENCY_KEY_REUSED`.

Venue and resource creation replays reconstruct their original responses from stored IDs and verified requests. Templates are immutable. Resource activation stores a complete snapshot so a later venue or resource deactivation cannot change a retry. The PostgreSQL upgrade converts older activation IDs to snapshots using venue activity at migration time, before the first release supporting activity changes. Booking-policy configuration, schedule assignment and resource-sport configuration use idempotent `PUT` replacements.

Lifecycle commands, physical blocks, attendance and time-zone corrections save a result snapshot in the same transaction as the change. Replaying a hold after confirmation or expiry returns the original HELD result and deadline. Check authorization before replay and replay before mutable state preconditions. Staff membership and dated overrides are idempotent replacements.

## Transaction and concurrency

Claim the key and perform the command in a coordinated transaction. Concurrent attempts with the same key must converge on one stored result. Do not finalize transient infrastructure failures that are safe to retry. Malformed or unauthenticated requests are rejected before command execution and do not claim the key.

The idempotency store owns access to the retry table. Its PostgreSQL claim uses `INSERT ... ON CONFLICT DO NOTHING` so a concurrent retry can wait for the other transaction and look up its result without aborting its own transaction. The store flushes pending JPA writes before checking expiry through JDBC. Replay reads a projection of the stored fingerprint and result columns, so it sees the current row after JDBC deletes or updates without loading a managed entity.

## Retention

Retain records for a configurable 24-hour MVP window:

```properties
reservator.idempotency.retention=24h
```

Set `RESERVATOR_IDEMPOTENCY_RETENTION` to override the positive duration. An expired key can be reused immediately. An hourly cleanup removes old records in the background.
