# PRD: Multi-sport Reservation Engine MVP

## Problem Statement

Players and club staff need a reliable way to discover real venue availability and reserve exclusive athletic resources for sports such as football, tennis, and padel. The obsolete pre-MVP implementation has been removed; the application is now built incrementally around the accepted organization, venue, multi-sport resource, identity, authorization, calendar, audit, concurrency, and API contracts required by web and mobile clients.

Customers must be able to choose a venue found by the wider application, see trustworthy availability in the venue's local time, hold one valid option, and complete a reservation without double booking. Staff need operational controls for direct and guest bookings, approvals, cancellations, blocks, and attendance follow-up. Organization admins need safe configuration and comprehensive audit visibility without gaining access to another organization.

## Solution

Build the target multi-sport reservation MVP as three explicit modules inside one Spring Boot modular monolith:

- Identity maps OIDC issuer/subject identities to stable internal user IDs.
- Catalog owns organizations, venues, bookable resources, global sports, and organization memberships.
- Reservation owns organization booking policies, resource-sport booking configuration, schedules, overrides, blocks, availability, idempotent holds, lifecycle transitions, audit history, and attendance outcomes.

Use venue-local calendar rules and offset-bearing public timestamps while persisting reservation boundaries as UTC instants. Calculate venue-level availability by sport and bounded local date range, returning valid starts and allowed durations. Revalidate every write under a PostgreSQL resource-row lock so one overlapping request wins across multiple application instances.

Expose a versioned HTTP API with explicit lifecycle commands, stable RFC 9457 errors, organization isolation, and mandatory idempotency keys on non-idempotent POST commands. Deliver through vertical TDD slices, using existing MockMvc behavior tests as the primary seam, PostgreSQL integration tests for database guarantees, and architecture tests for module boundaries.

## User Stories

1. As a customer, I want to authenticate through an OIDC provider, so that Reservator never manages my password.
2. As a returning customer, I want my reservations tied to a stable internal user identity, so that changing login providers does not lose my history.
3. As a customer, I want to choose a venue found by the wider application's location search, so that reservation concerns stay separate from discovery.
4. As a customer, I want to view availability for one chosen venue and sport, so that I can compare all matching resources without querying each one.
5. As a customer, I want to query a bounded local date range, so that I can plan several days ahead efficiently.
6. As a customer, I want availability displayed in the venue's local time with an explicit UTC offset, so that the booking time is unambiguous.
7. As a customer, I want to see each valid start with all durations available at that start, so that I can choose duration after viewing availability.
8. As a customer, I want unavailable times omitted without seeing whether another customer holds or booked them, so that other customers' activity remains private.
9. As a customer, I want only active organizations, venues, resources, sports, and booking configurations to appear, so that I cannot choose incomplete catalog entries.
10. As a customer, I want a whole physical resource reserved exclusively, so that no incompatible sport can be booked on it simultaneously.
11. As a customer, I want resource-sport-specific durations, start intervals, and buffers enforced, so that every option follows the club's operating rules.
12. As a customer, I want weekly hours, split daily windows, overnight operation, and date-specific hours reflected in availability, so that displayed options match real operations.
13. As a customer, I want daylight-saving gaps omitted and repeated times distinguished by offset, so that clock changes cannot silently move my reservation.
14. As a customer, I want to place a temporary hold on an exact resource, sport, start, and duration, so that checkout cannot lose the slot immediately.
15. As a customer, I want one active hold per organization, so that individuals cannot lock several unrelated resources while deciding.
16. As a customer, I want expired holds to stop blocking immediately even if cleanup is delayed, so that released capacity becomes available on time.
17. As a customer, I want a retried hold command to return the original result, so that a lost mobile response cannot create duplicates.
18. As a customer, I want an automatic-confirmation organization to transition my completed hold directly to confirmed, so that booking is immediate.
19. As a customer, I want a manual-approval organization to show my completed hold as pending approval, so that I understand staff must act.
20. As a customer, I want pending approval to have a deadline, so that my slot is not held indefinitely.
21. As a customer, I want to cancel my active reservation before the organization's cancellation deadline, so that I can release capacity within policy.
22. As a customer, I want policy outcomes captured when I book, so that later policy changes do not retroactively change my confirmation or cancellation terms.
23. As a customer, I want a neutral slot-unavailable response and refreshed options when a race is lost, so that I can recover without seeing private conflict details.
24. As a customer, I want my reservation history preserved rather than hard-deleted, so that I can understand past outcomes.
25. As a staff member, I want one membership to cover all venues in my organization, so that I can work across the club without venue-specific role setup.
26. As a staff member, I want to create a confirmed booking directly for a registered user, so that phone and desk bookings are operationally efficient.
27. As a staff member, I want to create a confirmed booking for an externally identified guest, so that unregistered visitors can be accommodated without storing their profile in reservation.
28. As a staff member, I want direct bookings to bypass customer hold, approval, notice, advance, and cancellation rules, so that staff can handle legitimate exceptions.
29. As a staff member, I want direct bookings still constrained by activation, sport, duration, schedules, blocks, overlap protection, and past-time rules, so that privileged access cannot corrupt availability.
30. As a staff member, I want to approve a pending reservation, so that manual-confirmation organizations can commit valid bookings.
31. As a staff member, I want to reject a pending reservation with a stable reason and optional note, so that the customer outcome and audit record are clear.
32. As a staff member, I want timed-out approvals rejected automatically, so that forgotten requests stop blocking resources.
33. As a staff member, I want to cancel organization reservations with a required reason, so that operational corrections remain accountable.
34. As a staff member, I want to block a resource for maintenance or a private event, so that physical unavailability is reflected across every sport.
35. As a staff member, I want a block that overlaps active reservations rejected with their IDs, so that I can resolve customers explicitly before blocking.
36. As a staff member, I want to filter reservations by time, status, venue, resource, sport, customer reference, creator, and attendance outcome, so that I can operate the schedule.
37. As a staff member, I want a previous-reservations view showing unrecorded attendance, so that I can follow up after visits.
38. As a staff member, I want to mark a past confirmed reservation attended or no-show, so that operational history reflects what happened.
39. As a staff member, I want attendance corrections to require a reason and remain audited, so that changes are accountable.
40. As a staff member, I want reservation and resource-block audit visibility for my organization, so that I can investigate operational changes.
41. As an organization admin, I want to manage multiple venues under one organization, so that one club can operate several locations.
42. As an organization admin, I want each venue to own a structured address, coordinates, and IANA time zone, so that local scheduling and future discovery are reliable.
43. As an organization admin, I want to create inactive bookable resources and activate them only after complete configuration, so that customers never see partial setup.
44. As an organization admin, I want to enable an existing global sport for a resource, so that organizations do not create duplicate sport concepts.
45. As an organization admin, I want one resource to support multiple sports, so that multi-use facilities are represented accurately.
46. As an organization admin, I want to configure allowed durations, start interval, buffer, and sport-specific availability, so that each resource-sport pairing follows real operations.
47. As an organization admin, I want reusable named weekly schedule templates, so that shared hours are not configured repeatedly.
48. As an organization admin, I want multiple windows on one day and explicit overnight end-day offsets, so that schedules represent split and late operating hours.
49. As an organization admin, I want date overrides to replace recurring hours for a resource or one resource-sport pairing, so that holidays and tournaments are deterministic.
50. As an organization admin, I want schedule changes to preserve existing reservations and warn about affected bookings, so that configuration never silently cancels customers.
51. As an organization admin, I want to block an entire venue, so that venue-wide physical closures affect every resource.
52. As an organization admin, I want venue blocks rejected with conflicting reservation IDs, so that closures are resolved deliberately.
53. As an organization admin, I want organization-wide booking policies for hold TTL, notice, advance window, confirmation, cancellation, and approval timeout, so that the MVP avoids per-resource policy complexity.
54. As an organization admin, I want policy changes to apply only to new holds, so that existing customer agreements remain stable.
55. As an organization admin, I want to add and remove already-provisioned staff users, so that routine staff access does not require identity-provider administration.
56. As an organization admin, I want every privileged mutation audited with actor, organization, action, target, time, correlation ID, and safe before/after data, so that I have comprehensive accountability.
57. As an organization admin, I want complete organization audit visibility, so that I can investigate configuration and booking changes.
58. As an organization admin, I want a guarded time-zone correction available only while a venue is inactive and has no future activity, so that existing schedules and bookings cannot shift silently.
59. As a platform operator, I want organizations and initial admins provisioned through internal processes, so that tenant creation is controlled during the MVP.
60. As a platform operator, I want global sports managed as stable reference data, so that organization admins select consistent concepts.
61. As a platform operator, I want technical logs, traces, database health, and error rates separate from staff operational views, so that implementation details and secrets remain private.
62. As an API client, I want every endpoint under a major version, so that web and mobile clients can upgrade independently.
63. As an API client, I want explicit approve, reject, cancel, complete, block, and attendance commands, so that lifecycle intent and authorization are unambiguous.
64. As an API client, I want RFC 9457 Problem Details with stable codes and trace IDs, so that recovery does not depend on parsing human text.
65. As an API client, I want malformed requests distinguished from semantic validation and state conflicts, so that I can correct requests appropriately.
66. As an API client, I want customer-safe errors and privileged conflict details, so that useful operations do not leak reservation information.
67. As an API client, I want Retry-After only for rate limits and temporary unavailability, so that transient retries are explicit.
68. As an API client, I want every non-idempotent POST command to require an idempotency key, so that retries converge on one result.
69. As a developer, I want modules to expose immutable commands/results rather than JPA entities, so that persistence remains encapsulated.
70. As a developer, I want cross-module references represented by IDs and database foreign keys, so that modules remain independent without losing integrity.
71. As a developer, I want one resource-row locking protocol for holds, direct bookings, and blocks, so that every application instance enforces the same overlap invariant.
72. As a developer, I want domain and architecture documentation to distinguish target behavior from implemented behavior, so that future work does not assume unfinished features exist.

## Implementation Decisions

- Deploy one Spring Boot modular monolith and one PostgreSQL database. Do not introduce internal HTTP calls or microservices.
- Organize the application into identity, catalog, and reservation modules with automated dependency rules.
- Identity owns internal user IDs and OIDC issuer/subject mappings. It owns no passwords or user profile data.
- Catalog owns organizations, venues, bookable resources, global sports, and one-organization staff/admin memberships.
- Reservation owns organization booking policy, resource-sport booking configuration, schedules, overrides, blocks, availability, idempotency, reservation lifecycle, transition history, audit integration, and attendance outcome.
- Public module services accept immutable commands and return immutable results. JPA entities and repositories remain internal.
- Cross-module persistence references use UUID identifiers, not JPA associations. Database foreign keys remain allowed.
- Use shared-schema multi-tenancy with organization identifiers on scoped records, organization-scoped queries, composite foreign keys, and 404 responses for inaccessible tenant data.
- Organizations may operate multiple venues. A staff/admin membership belongs to one organization and covers every venue in it.
- Venue stores intrinsic name, structured address, coordinates, active state, and IANA time zone.
- BookableResource replaces the legacy Court concept and represents one flat, independently reservable physical unit.
- Sport is database-managed global reference data with a stable code, display name, and active state; it is not a Java enum.
- ResourceSportConfiguration records supported sport, allowed durations, start interval, post-booking buffer, schedule restrictions, and active state.
- Create resources inactive and require complete booking configuration before activation.
- Use organization-scoped named schedule templates with multiple non-overlapping daily windows.
- A dated override fully replaces recurring windows for its target and date. Resource overrides affect all sports; resource-sport overrides affect one sport.
- Use resource and venue blocks for physical unavailability. Blocks affect every sport and are rejected when active reservations overlap.
- Use venue-local dates/times for schedule rules, explicit end-day offsets for overnight windows, and half-open interval semantics.
- Persist reservation and block boundaries as UTC instants using timestamp-with-time-zone columns. Public timestamps include offsets, and reservations snapshot the venue zone ID.
- Omit nonexistent DST starts and return repeated starts as distinct offset-bearing options.
- Availability queries are venue-level, filtered by sport and a bounded local date range of at most 14 days.
- Availability returns each valid start with all allowed durations; it does not return a raw occupancy grid or customer-visible conflict cause.
- Availability is advisory and initially uncached. Any future cache remains behind the reservation module.
- Hold commands provide resource, sport, offset-bearing start, and duration; the server computes the end.
- Customer reservations exclusively occupy the physical resource across all sports. Buffers extend the blocking interval.
- Lifecycle statuses are HELD, PENDING_APPROVAL, CONFIRMED, REJECTED, CANCELLED, and EXPIRED. Remove ambiguous BOOKED.
- Automatic mode completes HELD to CONFIRMED. Manual mode completes HELD to PENDING_APPROVAL, then staff approves or rejects.
- Staff/admin direct booking creates CONFIRMED without hold or approval and may target a registered user or guest.
- One active hold is allowed per customer per organization.
- Hold and approval expiration is timestamp-driven in conflict queries; background cleanup records final transitions.
- Organization booking policy is MVP-wide rather than venue/resource-specific. Derived confirmation and deadline outcomes are persisted and are not retroactive.
- Reservation owner is a typed USER or GUEST reference; created-by is always the authenticated internal user ID.
- Reservation state transitions and privileged mutations append immutable history/audit records in the same transaction.
- Attendance is separate from booking status with UNRECORDED, ATTENDED, and NO_SHOW.
- Use explicit lifecycle command endpoints rather than generic status PATCH operations.
- Version public HTTP paths with an api/v1 major prefix. Admin paths are organization-scoped; customer booking paths remain flatter after venue selection.
- Use page-based pagination with a maximum page size, whitelisted sorts, and deterministic secondary ID ordering.
- Use RFC 9457 application/problem+json errors with stable code and traceId extensions.
- Use 400 for malformed requests, 422 for understood content violating validation/domain rules, 409 for state conflicts, and the documented 401/403/404/429/500/503 semantics.
- Centralize HTTP conversion in GlobalExceptionHandler. Business services throw typed ApiException subclasses and never construct ProblemDetail.
- Require Idempotency-Key on every non-idempotent POST. Store scoped key, canonical request fingerprint, original result, and expiry separately.
- Configure idempotency retention as a positive application duration with a 24-hour default.
- ReservationService starts the booking transaction and calls a narrow catalog lock operation that joins it and selects the resource row for update.
- Every hold, direct booking, and block path uses the same resource-row lock and rechecks overlaps before insert.
- Use direct module service calls for same-transaction invariants, in-process events for optional reactions, and durable workflows only for required external effects.
- Rewrite the undeployed legacy database baseline cleanly; no production data migration compatibility is required.
- Follow mandatory red-green-refactor TDD in vertical slices and keep OpenAPI, error registry, domain wiki, and ADRs synchronized.

## Testing Decisions

- Prefer tests through public behavior. The primary seam is full Spring MockMvc API testing, following the existing API-test style.
- Every test method has a GIVEN/WHEN/THEN DisplayName.
- Retain fast H2 behavior tests for ordinary TDD feedback.
- Add PostgreSQL integration tests for SQL Liquibase migrations, pessimistic row locking, transactions, idempotency claims, and concurrency semantics.
- Add architecture tests proving identity, catalog, and reservation have no forbidden dependencies or cycles; repositories and entities cannot be accessed outside their module.
- Use an injected clock for holds, approval deadlines, booking/cancellation cutoffs, past-time validation, attendance eligibility, and cleanup behavior.
- Test weekly templates, multiple windows, full-replacement overrides, resource/sport intersection, half-open boundaries, buffers, overnight windows, DST gaps, and DST overlaps through availability behavior.
- Test that customer availability returns only valid starts/durations and hides conflict causes.
- Test lifecycle transitions for automatic and manual confirmation, expiry, approval timeout, rejection, cancellation, and terminal-state protection.
- Test that organization policy changes do not alter derived outcomes on existing reservations.
- Test role behavior and organization isolation, including 404 for cross-organization IDs and privileged-only conflict IDs.
- Test resource and venue activation/deactivation plus guarded time-zone changes.
- Test that audit entries and transition history commit with mutations and contain safe actor/correlation metadata.
- Test attendance recording only after reservation end, privileged authorization, and audited correction reasons.
- Test idempotency for same key/same payload, same key/different payload, simultaneous duplicate commands, expiry, and transient failure handling.
- Prove hot-slot correctness with distinct customers racing for one interval: exactly one succeeds and all other writes return SLOT_UNAVAILABLE.
- Prove distributed-resource concurrency so contention on one resource does not serialize unrelated resources.
- Add expiry-boundary and idempotency-storm scenarios.
- Add a Gatling hot-slot simulation after the corresponding public behavior and PostgreSQL correctness tests pass.
- Run the full Gradle test suite before each slice is considered complete.

## Out of Scope

- Teammate discovery, player profiles, teams, matchmaking, and matchup scheduling.
- Geospatial discovery/ranking inside reservation; the wider application selects the venue.
- Reservation-owned pricing, price snapshots, payments, refunds, invoices, or card data.
- Email, SMS, or push notifications.
- Durable outbox until a required external side effect exists.
- Recurring customer reservation series.
- Atomic rescheduling.
- Waitlists and fair slot-offer windows.
- Customer booking quotas beyond one active hold.
- Composite/divisible resources.
- Customer attendance confirmation, ratings, and feedback.
- Venue-specific staff permissions and multi-organization staff/admin membership.
- Staff invitation and identity-provider pre-provisioning.
- Calendar export and Google/Outlook synchronization.
- Resource enrichment such as surface, indoor/outdoor, lighting, accessibility, and photos.
- Business analytics dashboards and utilization reporting.
- Configurable audit retention and archival.
- Cursor pagination.
- Availability caching.
- PostgreSQL exclusion constraints and row-level security as defense-in-depth enhancements.
- Mixed-workload and long-running soak tests.
- Separating modules into independently deployed services.

## Further Notes

- The accepted target vocabulary is Organization, Venue, BookableResource, Sport, ResourceSportConfiguration, and opaque UserId. The removed Vendor, generic Court, BOOKED, and reservation username concepts must not be reintroduced.
- This PRD records the accepted MVP scope. Track delivery in [GitHub Issues](https://github.com/LaskasP/reservator/issues).
- The first executable tracer milestone provisions one organization/admin, configures one venue/resource/sport/schedule, exposes availability, creates an idempotent hold, completes automatic confirmation, rejects a concurrent overlap, and records audit history.
- Implementation should remain vertical and behavior-first rather than performing a large entity-by-entity rewrite.
- The OIDC provider remains replaceable; Okta is an expected initial provider.
- Follow-up issue decomposition should create independently deliverable tracer-bullet slices rather than one horizontal issue per layer.
