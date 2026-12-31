# Access, Tenancy, and Audit

## Authentication and internal identity

- OIDC providers authenticate users and issue access tokens.
- The security/identity layer resolves `(issuer, subject)` to a stable internal `UserId`.
- Reservation receives an authenticated actor context and never handles passwords, profiles, token parsing, or identity-provider entities.
- A `Customer` role is not an organization membership; customers may reserve across organizations.

## Organization roles

An internal user may hold `STAFF` or `ADMIN` membership in one organization in the MVP. That membership covers every venue in the organization.

| Capability | Customer | Staff | Admin |
|---|---:|---:|---:|
| View availability | Yes | Yes | Yes |
| Manage own reservation | Yes | Yes | Yes |
| Create direct or guest booking | No | Yes | Yes |
| Approve, reject, or cancel organization bookings | No | Yes | Yes |
| Record attendance | No | Yes | Yes |
| Create resource blocks | No | Yes | Yes |
| Create venue-wide blocks | No | No | Yes |
| Configure resources, sports, schedules, and policies | No | No | Yes |
| Manage staff membership | No | No | Yes |
| View complete organization audit | No | Limited | Yes |

Organization admins may add/remove an already-provisioned `STAFF` user. Organization creation, initial admin creation, and admin-role changes are internal platform operations.

## Tenant isolation

The MVP uses shared-schema multi-tenancy:

- Organization-scoped rows carry `organization_id`.
- Authorization derives organization membership from the authenticated user.
- Admin/staff paths may contain an organization ID, but request data never grants access.
- Customer requests may start with a single ID lookup to establish organization scope. Every subsequent organization-scoped query includes `organization_id`. Administrative queries use authorized membership from the outset. [ADR-0007](../adr/0007-resolve-customer-organization-scope.md)
- Another organization's entity is reported as `404 RESOURCE_NOT_FOUND`, not `403`.
- Composite foreign keys prevent cross-organization relationships.
- PostgreSQL row-level security is future hardening, not the MVP authority.

Slice 1 enforces organization scoping on venue creation and reads. A user without the matching `ADMIN` membership receives `404 RESOURCE_NOT_FOUND`, including when the organization or venue identifier belongs to another tenant.

## Audit versus observability

Keep three concerns distinct:

- **Audit:** who changed what and when.
- **Operations:** pending approvals, upcoming/past reservations, blocks, cancellations, and attendance follow-up.
- **Technical telemetry:** logs, traces, database health, and error rates for platform operators/developers.

Business analytics are not part of the MVP.

## Audited actions

Write audit evidence in the same transaction as every privileged mutation:

- direct booking, approval, rejection, cancellation, and attendance
- schedule template and override changes
- venue and resource blocks
- organization policy changes
- venue/resource/sport configuration changes
- resource activation/deactivation
- membership changes
- guarded venue time-zone changes

Each audit entry contains actor, organization, action, target type/ID, timestamp, correlation ID, and safe before/after data. Never record access tokens, secrets, stack traces, or unnecessary personal data.

Slice 1 implements this rule for venue creation. `VENUE_CREATED` is recorded in the same transaction as the venue and idempotency result. Its safe data contains the venue name and active state; OIDC subjects, tokens, credentials, and profile data are excluded.

Slice 2 applies the same transaction rule to `BOOKABLE_RESOURCE_CREATED`, `BOOKING_POLICY_CONFIGURED`, `SCHEDULE_TEMPLATE_CREATED`, `RESOURCE_SCHEDULE_ASSIGNED`, `RESOURCE_SPORT_CONFIGURED`, and `BOOKABLE_RESOURCE_ACTIVATED`. Safe data records configuration identifiers and non-sensitive rule values, never OIDC subjects or tokens. Organization-scoped service lookups return `404 RESOURCE_NOT_FOUND`, while composite foreign keys prevent cross-tenant resource, template, assignment, and configuration rows.

## Audit visibility

Organization admins grant and revoke STAFF for existing internal users. A grant covers every venue of that organization. Direct bookings and staff decisions record reservation history and audit entries. Block conflicts produce a separate rejection entry after the unsuccessful write rolls back. Attendance correction notes are stored privately and excluded from both the customer and audit list responses.

- Admins see all audit activity for their organization.
- Staff see reservation and resource-block activity needed for operations.
- Customers do not access the audit log; they receive customer-safe reservation history.
- Audit retention is indefinite for the MVP. Retention and archival policies are future work.

## Operational reservation filters

Staff and admin lists support start range, past visits, status, venue, resource, sport, reserved-for ID, created-by actor and attendance. Blocks can be filtered by start range, venue and resource. [Pagination and filtering](../api/http-api-contract.md#pagination-and-filtering) describes the accepted sort fields, role restrictions and page limits.
