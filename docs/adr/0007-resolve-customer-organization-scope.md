# ADR-0007: Resolve organization scope at customer entry points

- Status: Accepted
- Date: 2026-12-30
- Amends the query rule in [ADR-0006](0006-use-shared-schema-multi-tenancy.md)

## Context

Customers may book across organizations. The availability URL has a venue ID, and the hold command has a resource ID. Neither supplies an organization. Inferring ownership from the first child row requires an unscoped collection query and fails for an empty venue.

## Decision

Allow a single-record lookup by globally unique ID to establish scope at a customer entry point. The owning module exposes only the facts needed for that operation.

| Entry point | Scope resolution |
|---|---|
| Browse a venue | Catalog resolves the active venue's organization. Query active resources by both organization and venue. |
| Place a hold | Catalog resolves the resource's organization and venue. Recheck both IDs and active state when locking the resource. |
| Manage an existing reservation | Reservation resolves the ID together with the authenticated customer reference. A guest reference never grants customer access. |

Use the resolved organization in all subsequent scoped queries, including policy, schedules, conflicts and retries. A resolved ID grants no staff privileges. Administrative and operational calls must first establish authorized membership and scope their target lookups to that organization. Global sport reference data and identity mappings have independent keys.

## Consequences

Customer URLs stay independent of administration paths. Scope resolution is explicit and testable even when a venue has zero resources. Test mismatched parent IDs, inactive targets and another customer's reservation ID. Keep composite foreign keys as a second check on writes.
