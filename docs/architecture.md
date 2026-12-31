# Reservator MVP architecture

Reservator runs as one Spring Boot application backed by one PostgreSQL database. Web and mobile clients use the versioned HTTP API. The domain modules communicate through Java service calls inside the same process, so a command can update data owned by more than one module in a single transaction. [Modular monolith decision](adr/0001-use-a-modular-monolith.md)

The [HTTP contract](api/http-api-contract.md) lists available operations. Delivery is tracked in [GitHub Issues](https://github.com/LaskasP/reservator/issues).

## Modules and dependencies

The application entry point is `com.skouna.reservator.ReservatorApplication`. Code under that package is organized by module and feature.

| Module | Owns today | Public Java entry points |
|---|---|---|
| `identity` | Internal user IDs and OIDC issuer/subject mappings. | `IdentityService` resolves an external identity to an opaque internal user ID. |
| `catalog` | Organizations, memberships, venues, bookable resources, and global sport reference data. | `OrganizationService`, `VenueService`, `BookableResourceService`, and `SportService` expose commands and results for catalog facts. |
| `reservation` | Setup workflows, policy, schedules, availability, bookings, operational views, audit and retry records. | `AvailabilityService` browses options. `ReservationService` places holds and direct bookings. `ReservationLifecycle` handles transitions. `BookingCalendar` shares schedule and occupancy checks. |

```mermaid
flowchart LR
    Client[HTTP client] --> API["/api/v1 controllers in reservation"]
    API --> Actor[AuthenticatedActorResolver]
    Actor --> Identity[IdentityService]
    API --> Commands[Reservation feature services]
    Commands --> Catalog[Catalog services]
```

Reservation calls catalog services for facts such as venue activity and resource state. The HTTP adapter resolves the authenticated actor through the security layer and passes the internal user ID to the command. Catalog stores the same internal user ID on organization memberships. Each feature keeps its JPA entities and repositories package-private. Modules exchange immutable commands, results, and IDs. Database foreign keys can enforce relationships across module tables while Java entities reference those rows by ID. [Module boundary decision](adr/0003-separate-domain-modules.md)

## Where code belongs

Keep a single Gradle application. Place classes together by feature under `com.skouna.reservator`. Add a package when its first behavior lands.

```text
ReservatorApplication
config/security        JWT authentication and actor resolution
exception              ApiException, ErrorCode and Problem Details mapping
identity/user          OIDC mapping and internal user accounts
catalog/
  organization         Provisioning, memberships and organization access
  venue                Location, zone and active state
  resource             Physical resource, activation and row locking
  sport                Platform-managed sport reference data
reservation/
  staff                Membership commands and audit coordination
  venue                Venue administration across modules
  resource             Resource setup, activation checks and sport configuration
  policy               Organization policy and derived booking deadlines
  schedule             Templates, assignments, overrides and local-time rules
  availability         Customer query, eligibility and grouped options
  booking              Holds, lifecycle, occupancy, blocks, operational reads and attendance
  audit                Privileged changes and safe audit queries
  idempotency          Scoped keys, request fingerprints and replay
```

Within a feature, a controller maps HTTP DTOs to immutable commands. A concrete Spring service owns the use case and its transaction. Keep validation and state changes close to the data they govern. Extract a plain Java calculation when a rule is shared or benefits from deterministic examples. Use a package-private Spring Data repository and entity only where the feature owns stored data.

The availability query computes options on demand. Its controller calls a query service that loads catalog and booking facts, applies time rules and groups valid durations by resource and start. Add a Java interface when a second implementation or an actual integration needs it.

### Dependency direction inside reservation

```mermaid
flowchart TD
    Availability[availability query] --> Booking[booking occupancy and commands]
    Availability --> Schedule[schedule rules]
    Booking --> Schedule
    Availability --> Resource[resource configuration]
    Booking --> Resource
    Resource --> Schedule
    Resource --> Policy[policy]
    Booking --> Policy
    Availability --> Policy
```

Keep the schedule calculation independent of reservation history. For example, when a dated override requires an impact check, a use case in `booking` loads existing reservations and asks `schedule` to evaluate the proposed hours. This keeps the dependency one-way. Group customer and staff transitions around the same reservation state. Split controllers by operation or audience as needed.

## How an admin write works

Venue creation shows how the layers work together.

1. Spring Security authenticates the JWT. `AuthenticatedActorResolver` maps the issuer and subject to an internal user ID.
2. `VenueController` passes the actor, organization ID, idempotency key, and venue data to `VenueCommandService`.
3. The command service opens a transaction and asks `OrganizationService` to check admin membership and lock the organization row. The command then validates the input and checks whether the key has already been used for that payload.
4. On first execution, `VenueService` saves the venue. The command records the idempotency result and the `VENUE_CREATED` audit entry in the same transaction. An identical retry resolves to the same venue.

Resource setup follows the same division of responsibilities. Catalog owns the resource and its activation state. Reservation checks that the organization has a booking policy and that the resource has a schedule assignment and an active resource-sport configuration before asking catalog to activate it. [HTTP API contract](api/http-api-contract.md) · [Idempotency contract](api/idempotency.md)

## Data, tenancy, and verification

- **Persistence.** Services own transactions. Package-private feature repositories own database access. Use Spring Data JPA for ordinary aggregate persistence and keep specialized SQL for operations such as atomic retry claims, occupancy queries and operational projections. [Persistence decision](adr/0009-use-feature-repositories.md) applies to both approaches. Liquibase applies formatted SQL changesets from `src/main/resources/db/changelog/` through the master changelog.
- **Tenant isolation.** Organization-scoped admin lookups use the organization ID and authenticated membership. An inaccessible organization or entity returns `404 RESOURCE_NOT_FOUND`. Composite foreign keys protect relationships such as resource-to-venue and schedule assignments across the shared schema. [Shared-schema tenancy decision](adr/0006-use-shared-schema-multi-tenancy.md)
- **Tests.** H2 runs the fast behavior tests. PostgreSQL Testcontainers exercises migrations, tenant constraints, retry claims, customer and resource locks, expiry, direct booking, blocks and overrides. `ModuleBoundaryTest` checks compiled dependency direction, package-private persistence types and direct database access. During code review, check SQL strings and text blocks to confirm the owning repository or store contains them.

## Customer booking path

### Browse availability · slices 3–4

1. Resolve the venue and active organization through catalog. Load active resources in that scope and their configured sport restrictions. [Customer scope](adr/0007-resolve-customer-organization-scope.md)
2. Keep the rules for generating and checking a start in `schedule`. Use the same calculation for browsing and writing. Give it immutable facts, including venue zone, local windows, start interval, durations and buffer. Interpret local times with `java.time`, then compare half-open intervals as instants. [Scheduling](adr/0002-own-the-scheduling-model.md) · [Time zones](adr/0004-use-venue-time-zones-and-utc-instants.md)
3. `AvailabilityService` asks `BookingCalendar` for available candidates and physical occupancy. The booking command calls the same calculation after locking the resource. [Availability contract](domain/availability-and-scheduling.md)

### Claim a start and manage a reservation · slices 5–13

Store a hold as a reservation in state `HELD`. Completing it changes the same record. Keep transition history, blocking intervals and attendance with that record's owning feature. A background task can record expiry later because reads and writes evaluate deadlines directly. Use one injected clock and pass the decision time into the rules. [Lifecycle](domain/reservation-lifecycle.md)

| What can race | How the MVP resolves it |
|---|---|
| A response is lost after commit | Authorize the retry and replay the recorded outcome for the same key and payload. |
| Two customers choose the same physical resource, even for different sports | Lock the resource through catalog and recheck overlap across all sports, including buffers. |
| One customer claims two resources in an organization | Serialize new holds for that customer and organization before taking the resource lock. |
| A venue block races with a new resource | Lock the venue before enumerating resources. Store the block at venue scope. |
| Completion races with expiry | Check the current state and deadline under the resource lock and append history in the same transaction. |

The [resource lock decision](adr/0005-use-resource-row-locks.md) and [write protocol](adr/0008-coordinate-reservation-writes.md) define the transaction order. The existing organization lock serves setup commands. Booking commands use narrower locks.

The booking repository uses Spring Data projections to resolve scope without managing reservation state. It loads a managed entity after the resource lock and writes changes with JPA dirty checking. The feature assigns reservation and transition IDs before insertion, so the repository uses JPA persist for these known-new rows. It flushes reservations before inserting history to satisfy the foreign key. State and history are flushed before dependent JDBC reads. Lifecycle responses use a scoped reread to capture the stored timestamp precision for replay.

The customer guard uses SQL to create and lock the guard row safely under concurrent first requests. Occupancy SQL applies time and buffer predicates across sports. Block writes append the row consumed by the booking repository's interval queries. The operational read repository uses SQL to apply effective status consistently to filters, counts and pages.

On PostgreSQL 17, the first hold used 21 SQL statements and automatic completion used 9, both before and after the reservation persistence migration. These totals count SELECT, INSERT, UPDATE and DELETE calls from the booking service entry points with the same configured resource and schedule range implementation.

## Infrastructure limits for the MVP

PostgreSQL is the source of truth. Keep the booking result, history, required audit evidence and retry outcome in one commit. Return the decision synchronously. A message broker, distributed lock, availability cache and separate read database are outside the MVP. Revisit a transactional outbox when a required external action must survive a process crash after commit. [Deferred work](https://github.com/LaskasP/reservator/issues/15)
