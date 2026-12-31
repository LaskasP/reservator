# Availability and Scheduling

## Ownership

Reservation owns recurring schedules, dated overrides, resource-sport restrictions, blocks, and availability. It uses catalog snapshots for active organization, venue, resource, sport, and venue time-zone facts.

## Weekly schedules

- Recurring hours use organization-scoped named `ScheduleTemplate` records.
- Multiple non-overlapping windows are allowed on one weekday.
- Resources and resource-sport configurations may reuse templates.
- Editing a shared template intentionally affects every attached target.
- Existing reservations are never silently cancelled by a schedule change.

## Dated overrides

- A dated override fully replaces the recurring windows for its target and local date.
- It may close the target or provide one or more replacement windows.
- A resource override affects every sport on that resource.
- A resource-sport override affects only that sport.
- Existing reservations are grandfathered; an admin receives affected reservation information and resolves them explicitly.

## Blocks

- `ResourceBlock` represents physical unavailability across every sport on one resource.
- `VenueBlock` represents physical unavailability across every resource in one venue.
- Staff may create resource blocks; only admins create venue-wide blocks.
- Block creation is rejected when active reservations overlap it.
- A venue block applies to resources created or activated during its interval. Include inactive resources with existing bookings when checking conflicts. [Write protocol](../adr/0008-coordinate-reservation-writes.md)
- Privileged errors return conflicting reservation IDs; customer errors never expose them.

## Time model

- Every venue owns an IANA zone ID such as `Europe/Athens`.
- Schedule rules are expressed in venue-local dates and times.
- Reservations and blocks store UTC instants using `TIMESTAMP WITH TIME ZONE`.
- Public timestamps include an offset.
- Reservations snapshot the venue zone ID used when created.
- A window crossing midnight carries an explicit `endDayOffset` of `0` or `1`.
- All intervals are half-open: `[start, end)`.

### DST behavior

- Nonexistent local starts during a spring-forward gap are omitted.
- Repeated local starts during a fall-back overlap become two distinct options with different offsets.
- A hold submits the exact offset returned by availability.

For example, a Tuesday 23:40–01:10 window with a 30-minute grid offers Wednesday starts at 00:10 and 00:40 when the duration and buffer fit. In New York on 2027-11-07, `01:30-04:00` and `01:30-05:00` are one elapsed hour apart. Each option has its own valid durations.

## Resource-sport configuration

Each active configuration defines:

- resource ID and sport ID
- allowed duration values
- start interval
- post-booking buffer, defaulting to zero
- optional recurring sport restriction template
- optional dated sport overrides

The customer books the whole physical resource. A booking blocks every sport on it. Buffers extend the blocking interval but not the customer-visible booked duration.

### Implemented in slice 2

- Organization admins can create a named weekly schedule template containing venue-local `dayOfWeek`, `startTime`, `endTime`, and `endDayOffset` values.
- Template creation rejects invalid or overlapping half-open windows. Overnight values are stored now; split/overnight/DST availability expansion remains slice 4.
- A reservation-owned assignment links one recurring template to a resource by organization-scoped IDs.
- An admin can enable the platform-managed `padel` Sport with positive, unique allowed durations, a positive start interval, and a non-negative post-booking buffer.
- Resource activation requires organization booking policy, a resource schedule assignment, and at least one active resource-sport configuration.
- The eligibility query excludes inactive resources and resources at inactive venues.

### Implemented in slices 3 and 4

The customer query uses the venue's current organization, time zone and booking policy. It generates starts at the configured interval from each resource window's opening. A sport restriction narrows this grid. Both the duration and buffer must fit. Minute durations are elapsed time, including on days with clock changes. The response groups starts by their local start date, including spillover from the previous day.

The earliest start is the current instant plus minimum notice. The last permissible date is today in the venue zone plus the maximum advance days, inclusive. For example, an Athens window from 08:00 to 10:15 with a 30-minute grid, 60 and 90 minute durations and a 15-minute buffer permits both durations at 08:30 and only 60 at 09:00.

## Effective availability algorithm

For each requested venue-local date:

1. Verify organization, venue, resource, sport, and resource-sport configuration are active.
2. Resolve resource windows from the dated override or recurring template.
3. Resolve sport restrictions from the dated override or recurring template.
4. Intersect resource and sport windows.
5. Generate candidate starts using the resource-sport start interval.
6. Test every allowed duration and its post-booking buffer.
7. Remove candidates overlapping venue blocks, resource blocks, active holds, pending approvals, or confirmed reservations.
8. Return each valid start with the durations valid at that start.

Customer responses contain available options only; they do not reveal why another time is unavailable. Staff/admin operational APIs may expose authorized causes.

## Availability query

The external discovery flow selects a venue using client location outside reservation. Reservation accepts a venue-level query filtered by sport and a maximum of 14 inclusive local dates.

Example response for a single option:

```json
{
  "venueId": "...",
  "sportId": "...",
  "resources": [
    {
      "resourceId": "...",
      "starts": [
        {
          "startsAt": "2026-07-15T18:00:00+03:00",
          "allowedDurationsMinutes": [60, 90]
        }
      ]
    }
  ]
}
```

Availability is advisory. Browsing and hold creation share the same schedule calculation. Hold creation reloads facts under a database resource lock. Compute the blocking interval as `[startsAt, endsAt + buffer)` and preserve that end when configuration changes. Adjacent intervals may touch.

## Hold input

```json
{
  "resourceId": "...",
  "sportId": "...",
  "startsAt": "2026-07-15T18:00:00+03:00",
  "durationMinutes": 90
}
```

The server validates duration and offset and computes `endsAt`.

## Physical closures and dated hours

Resource blocks cover every sport. Venue blocks also cover resources added later. Authorized operators provide exact offset-bearing endpoints and a private reason. A block touching an existing blocking end is allowed. A block intersecting play or its buffer fails with `RESOURCE_BLOCK_CONFLICT` and the affected reservation IDs. The rejected attempt is audited.

Admins replace all windows for one local date and scope. Empty windows close the date. A resource-sport replacement restricts that sport within the resource's hours. An explicit next-day closure also cuts off overnight hours at midnight. Without a replacement, weekly hours apply.

Preview evaluates the replacement and rolls it back. Apply takes the same resource lock as a hold and calculates warnings again using the original occupied intervals, including buffers. A schedule change leaves existing holds and confirmations intact. See [the HTTP examples](../api/http-api-contract.md#organization-operations).
