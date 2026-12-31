# HTTP API Contract

## Boundary

Web and mobile clients call the modular monolith over HTTP. Modules call Java services directly; they do not call these endpoints internally.

All public endpoints use a major-version prefix:

```text
/api/v1/...
```

Additive changes remain in `v1`. Breaking request, response, semantic, or error-code changes require a new major version.

## Resource shape

Administration uses explicit organization scoping:

```text
/api/v1/organizations/{organizationId}/venues
/api/v1/organizations/{organizationId}/booking-policy
```

Slice 1 implements:

```text
POST /api/v1/organizations/{organizationId}/venues
GET  /api/v1/organizations/{organizationId}/venues/{venueId}
```

Venue creation requires an authenticated OIDC principal and an `Idempotency-Key` UUID header. The request contains a name, structured address, latitude, longitude, IANA time-zone identifier, and initial active state. Only the matching organization `ADMIN` can create or read the venue.

Slice 2 implements:

```text
POST /api/v1/organizations/{organizationId}/venues/{venueId}/resources
PUT  /api/v1/organizations/{organizationId}/booking-policy
POST /api/v1/organizations/{organizationId}/schedule-templates
PUT  /api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/schedule
PUT  /api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/sports/{sportCode}
POST /api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/activate
```

Resource and schedule-template creation plus resource activation require an `Idempotency-Key` UUID header. The `PUT` commands are naturally idempotent replacements. Only the matching organization `ADMIN` may call these setup endpoints. Resource creation never accepts an active state; explicit activation returns `422 RESOURCE_CONFIGURATION_INCOMPLETE` until policy, recurring schedule, and active resource-sport configuration are all present.

### Weekly availability

Authenticated customers can browse a venue without organization membership.

```http
GET /api/v1/venues/{venueId}/availability?sportCode=padel&from=2027-01-04&to=2027-01-17
```

Both ISO dates are inclusive in the venue time zone. The range covers 1–14 days. The result contains `venueId`, the resolved `sportId` and an array of resources with available starts. A missing or inactive venue, inactive organization or inactive sport yields an empty array. An unknown sport code gives `404 RESOURCE_NOT_FOUND`, a reversed or oversized range gives `422 VALIDATION_FAILED`, and missing parameters or unreadable dates give `400 MALFORMED_REQUEST`.

The resource-sport PUT accepts an optional `scheduleTemplateId`. Assign a template in the same organization to narrow the resource hours. Omitting it or sending null clears the restriction. See [availability and scheduling](../domain/availability-and-scheduling.md).

### Customer reservations

All commands require a UUID `Idempotency-Key`. Read the current reservation with GET after a retry because the original command result is stable.

```http
POST /api/v1/reservations/holds
Content-Type: application/json
Idempotency-Key: 872d62ea-6a48-4f76-9397-dc677e96bdec

{
  "resourceId": "3e919b06-17cc-48ec-889b-c3da796d4b17",
  "sportId": "00000000-0000-0000-0000-000000000001",
  "startsAt": "2027-01-11T08:00:00+02:00",
  "durationMinutes": 60
}
```

A successful hold returns 201 with `id`, `status: HELD`, the interval and `holdExpiresAt`. The owner may call the following endpoints. Completion and cancellation take no body and return 200.

```text
GET  /api/v1/reservations/{id}
POST /api/v1/reservations/{id}/complete
POST /api/v1/reservations/{id}/cancel
```

Completion returns `CONFIRMED` or `PENDING_APPROVAL` with an approval deadline. See [lifecycle and reasons](../domain/reservation-lifecycle.md).

### Organization operations

These paths are relative to `/api/v1/organizations/{organizationId}`. Every POST requires a UUID retry key. The server verifies current membership before replay.

| Method and path | Role | Body or behavior |
|---|---|---|
| `PUT` or `DELETE /staff/{userId}` | Admin | Grant or remove organization staff access for an existing internal user. |
| `POST /reservations/direct` | Staff or admin | Supply `reservedForType` (USER or GUEST), `reservedForId` and an `option` object with the four hold fields. Returns 201 and a confirmed booking. |
| `POST /reservations/{id}/approve` | Staff or admin | No body. Confirms a pending reservation. |
| `POST /reservations/{id}/reject` or `/cancel` | Staff or admin | Required `reasonCode` and optional privileged `note`. |
| `POST /reservations/{id}/attendance` | Staff or admin | Supply `attendance` as ATTENDED or NO_SHOW. Corrections require `reasonCode` of RECORDED_IN_ERROR or NEW_INFORMATION. A private `note` is optional. |
| `POST /venues/{venueId}/resources/{resourceId}/blocks` | Staff or admin | Offset-bearing `startsAt`, `endsAt` and a private `reason` of 1–255 characters. |
| `POST /venues/{venueId}/blocks` | Admin | Same fields, all resources including future additions. |
| `PUT /venues/{venueId}/resources/{resourceId}/overrides/{date}` | Admin | Replace resource hours for a venue-local ISO date. |
| `PUT /venues/{venueId}/resources/{resourceId}/sports/{sportId}/overrides/{date}` | Admin | Replace hours for one configured sport UUID. |
| `PUT /venues/{venueId}/active` | Admin | Supply `{"active":false}` to deactivate a venue. |
| `PUT /venues/{venueId}/resources/{resourceId}/deactivation` | Admin | Deactivate a resource without cancelling bookings. |
| `POST /venues/{venueId}/time-zone-corrections` | Admin | Supply an IANA zone such as `{"timeZone":"Europe/Athens"}`. The venue must be inactive and clear of future activity. |

For either override path, send `{"windows":[]}` to close or `{"windows":[{"startTime":"08:00","endTime":"12:00","endDayOffset":0}]}` to set special hours. Append `?preview=true` to see `impactedReservationIds` without persisting. Apply rechecks the impact under lock. Affected bookings remain in force.

A rejected block returns 409 and `conflictingReservationIds` to its authorized operator. Customer overlap errors expose only `SLOT_UNAVAILABLE`.

## Time representation

- Availability requests use venue-local dates and a bounded date range.
- Booking and block timestamps are ISO-8601 values with offsets.
- Hold requests use `startsAt + durationMinutes`; the server computes `endsAt`.
- API examples must show offsets.

## Pagination and filtering

MVP list APIs use page-based pagination:

```text
?page=0&size=50&sort=startsAt,asc
```

Organization reads use zero-based pages, default size 20, maximum 100, and ascending ID as the tie-breaker. The result includes `items`, `page`, `size`, `totalElements` and `totalPages`.

- `GET /reservations` accepts `startFrom` inclusive and `startTo` exclusive with offsets, `status`, `venueId`, `resourceId`, `sportId`, `reservedForId`, `createdByUserId` and `attendance`. Use `past=true&status=CONFIRMED&attendance=UNRECORDED` for unresolved visits.
- `GET /blocks` accepts the same start range, venue and resource filters. A resource filter includes closures of its venue. Both lists sort by `startsAt,asc` or `startsAt,desc`.
- `GET /audit` accepts `from` inclusive and `to` exclusive as instants, `actorId`, `action`, `targetType` and `targetId`. Sort by `occurredAt,desc` (default) or `occurredAt,asc`. Staff see reservation and resource block entries. Admins see the whole organization.

## Public Java service boundary

The HTTP controller calls the same narrow Java facade used by other modules, for example `ReservationService`. It accepts immutable command records and returns immutable result records. JPA entities are never serialized or returned.

## Error and retry contracts

- Every failed request uses [Problem Details](errors.md).
- Every non-idempotent `POST` command requires [Idempotency-Key](idempotency.md).
- `429` and temporary `503` responses may carry `Retry-After`.
- Clients must not automatically retry validation or business conflicts.

## OpenAPI

Every controller, operation, DTO, status, error, and example is documented with OpenAPI annotations. OpenAPI and `docs/api/` must remain consistent.
