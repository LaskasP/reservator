# Domain Model and Module Boundaries

## Scope

The reservation domain owns bookability and booking state. It does not own teammate discovery, player profiles, teams, matchmaking, pricing, payment execution, geospatial discovery, or outbound notifications.

The application is a modular monolith: one Spring Boot deployment and one PostgreSQL database, with explicit Java module boundaries and no internal HTTP calls.

## Modules

### Identity

Owns a minimal internal identity mapping:

- `UserAccount`: stable internal UUID.
- `OidcIdentity`: `(issuer, subject) -> userAccountId`.
- Just-in-time provisioning may create the mapping after the first valid OIDC login.

It owns no passwords. OIDC providers such as Okta authenticate users. The reservation module receives only an opaque `UserId` in an authenticated actor context.

### Catalog

Owns intrinsic, non-booking facts:

- `Organization`
- `Venue`
- `BookableResource`
- Global `Sport`
- `OrganizationMembership`

An organization can operate multiple venues, including venues in different time zones. A staff/admin membership belongs to exactly one organization in the MVP and covers all its venues.

### Reservation

Owns every fact that determines whether, when, and how a resource can be booked:

- `OrganizationBookingPolicy`
- `ResourceSportConfiguration`
- `ScheduleTemplate`
- `ScheduleOverride`
- `VenueBlock`
- `ResourceBlock`
- Availability calculation
- Holds and reservations
- Reservation transition history
- Attendance outcome
- Reservation-related audit behavior

## Dependency direction

```text
reservation HTTP controller -> security actor resolver -> identity
                            -> reservation feature service -> catalog
```

Reservation may call a narrow catalog Java service and consume immutable snapshots. Catalog does not depend on reservation.

## Persistence boundaries

- JPA entities and repositories are internal to their owning module.
- Public module services accept immutable commands and return immutable results.
- Cross-module persistence references use UUIDs, not JPA associations.
- Database foreign keys may cross module-owned tables to preserve integrity.
- Organization-scoped composite foreign keys prevent cross-tenant relationships.

Example:

```sql
FOREIGN KEY (resource_id, organization_id)
REFERENCES bookable_resource (id, organization_id)
```

## Catalog relationships

```text
Organization
  ├─ Venue (address, coordinates, time zone)
  │    └─ BookableResource (name, description, lifecycle)
  └─ OrganizationMembership (user ID, STAFF or ADMIN)

Sport (global reference data)

Reservation-owned ResourceSportConfiguration
  ├─ resourceId -> BookableResource
  ├─ sportId -> Sport
  ├─ allowed durations
  ├─ start interval
  ├─ post-booking buffer
  └─ schedule restrictions
```

## Lifecycles

- New resources are `INACTIVE`.
- Admins configure bookability and explicitly activate a resource.
- Activation validates that at least one complete resource-sport configuration exists.
- Catalog entities with history are deactivated rather than hard-deleted.
- Existing reservations remain addressable after deactivation or renaming.

## Venue location and time zone

Catalog owns canonical structured address, latitude, longitude, IANA time zone, and active state. Discovery may index these values but remains outside reservation.

Changing a venue time zone is a guarded command:

1. Admin authorization is required.
2. Venue and resources are locked in one transaction.
3. Venue must be inactive.
4. No active hold, pending approval, confirmed booking or physical block may extend beyond the decision time. Check every resource, including inactive ones. Ignore holds and approvals past their deadlines.
5. A blocked change returns `409 VENUE_TIME_ZONE_CHANGE_BLOCKED`.
6. A successful change is audited. Historical reservations keep their original zone ID and instants.

## Organization provisioning

Creating an organization and its first admin is an internal platform process. Organization admins may add or remove already-provisioned `STAFF` users. Admin-role changes remain internal during the MVP.

### Implemented in slice 1

- `IdentityService` resolves a validated OIDC `(issuer, subject)` pair to a stable opaque `UserId`. The identity tables contain only the internal account ID and OIDC mapping; they contain no password, credential, or profile fields.
- `OrganizationService.provision` is the internal Java operation that creates one organization and its initial `ADMIN` membership. No public organization-provisioning or admin-role endpoint exists.
- Catalog exposes `VenueService` with immutable command/result records. Its JPA entity and repository remain package-private.
- Reservation's venue command facade consumes the authenticated actor context and calls catalog directly in the same process and transaction; there is no internal HTTP call.
- `POST /api/v1/organizations/{organizationId}/venues` creates the first venue and `GET /api/v1/organizations/{organizationId}/venues/{venueId}` reads it.
- Venue creation locks the owning organization inside the command transaction so concurrent requests sharing an idempotency key converge on one venue result.

### Implemented in slice 2

- Catalog exposes `BookableResourceService` and `SportService` through immutable command/result records. Resource and Sport entities and repositories remain package-private.
- A new bookable resource stores organization and venue UUIDs rather than a JPA relationship and always starts inactive.
- Global `Sport` records are platform-owned reference data with unique stable codes. The initial migration supplies active `padel`; no organization-admin Sport-creation endpoint exists.
- Reservation owns organization booking policy, weekly schedule templates/windows, resource schedule assignments, resource-sport configuration, and normalized allowed-duration rows.
- Explicit activation validates all three required booking facts before changing catalog lifecycle state. Incomplete setup returns `422 RESOURCE_CONFIGURATION_INCOMPLETE` with actionable field problems.
- `AvailabilityEligibilityService` resolves the active venue's organization through catalog, then lists resources by organization and venue. It returns only active resources with policy, schedule, and an active configuration for the selected sport.
