# Reservator Project Catch-up

The working tree covers the customer booking flow and venue operations. The application runs as a Spring Boot modular monolith with PostgreSQL. Booking decisions are synchronous and use database transactions.

## What has been built

| Slices | Capabilities |
|---|---|
| 1–2 | Resolve OIDC identities, provision organizations and admins, configure venues, activate resources and assign sports, policies and operating hours. |
| 3–4 | Browse up to 14 venue-local dates. Return durations by resource and start, including split shifts, overnight windows and daylight-saving transitions. |
| 5–6 | Place an exclusive hold, replay a lost response, complete or cancel, and release expired holds even before cleanup. |
| 7–8 | Assign staff, book registered users or guests directly, approve or reject requests and enforce decision deadlines. |
| 9–11 | Block a resource or venue, preview and apply dated changes, deactivate a resource or venue and guard time-zone corrections. |
| 12–13 | Filter bookings, blocks and audit entries by organization and role. Record attendance and audit corrections. |

## How to verify

1. Run `gradlew.bat test` with JDK 26 and Docker available. Check the PostgreSQL test reports for skips.
2. Follow the [HTTP contract](api/http-api-contract.md) from availability to a hold, then complete it and read the reservation. Repeating the original hold key returns the original hold result.
3. For a manual policy, approve the pending request as staff. The competing customer sees no conflicting reservation ID. An authorized operator attempting a conflicting block receives the affected IDs.

## Scope

Internal provisioning and platform-managed sports remain prerequisites. Payment, notifications, business analytics and external delivery infrastructure are listed in [deferred work](https://github.com/LaskasP/reservator/issues/15).

The [architecture guide](architecture.md) maps current code to the accepted decisions. Delivery status and dependencies are tracked in [GitHub Issues](https://github.com/LaskasP/reservator/issues).
