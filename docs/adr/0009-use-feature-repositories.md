# ADR-0009: Use feature repositories with Spring Data JPA by default

- Status: Accepted for the target architecture
- Date: 2026-12-31
- Extends [ADR-0003](0003-separate-domain-modules.md) and preserves [ADR-0008](0008-coordinate-reservation-writes.md)

## Context

Catalog and setup features already use JPA. Schedule override and operational booking services also build SQL and map rows. A change to window storage therefore touches the same class as the rules for overnight availability. Browsing can repeat overlapping override queries for each date. Changing the mapping technology alone would leave that query pattern intact.

Some operations need precise database semantics. Two first-time hold requests can contend before a customer guard row exists. A retry must atomically claim a unique key and leave the transaction usable if another request won. PostgreSQL supports both cases with conflict-safe inserts.

## Decision

Keep persistence inside package-private repositories or stores in the feature that owns the data. Services authorize requests, coordinate rules and own transaction boundaries. Keep SQL, row mapping, JDBC clients and direct access to the JPA persistence context inside the persistence layer. Expose immutable results and IDs across feature boundaries. Preserve [organization scope](0006-use-shared-schema-multi-tenancy.md) and the [customer entry points](0007-resolve-customer-organization-scope.md).

Use Spring Data JPA for ordinary aggregate reads and writes, including schedule overrides with their windows and reservation state changes. Use JPA pessimistic locks where they implement the required lock protocol. Keep Liquibase responsible for schema changes.

Allow native SQL or Spring JDBC behind the same boundary for a concrete reason such as an atomic claim, a customer guard, an occupancy range query or a paginated projection with computed status. Record the reason alongside the operation and cover its semantics with tests. A concrete query repository is sufficient. Choose range reads when a use case needs multiple dates and keep schedule calculations independent of database access.

Give each table one feature-level persistence owner. If JPA and SQL share a table, that owner must define write ordering, flush pending changes before dependent SQL reads and refresh or avoid stale managed state after SQL writes. Prefer projections for preliminary lookups and reload mutable facts after locking. Preserve the existing lock order, decision time and atomic commit of state, history, audit evidence and retry results.

## Consequences

Architecture tests enforce service and module boundaries. H2 behavior tests protect the public contract. PostgreSQL tests verify lock contention, rollback, retry claims and visibility across persistence mechanisms. Check query counts independently of mapping choices. Existing behavior and HTTP contracts stay unchanged.

## Alternatives considered

- Requiring JPA for every operation would obscure conflict handling and complicate some projections.
- Handwriting all persistence would duplicate routine mapping and update logic already supported by JPA.
- Allowing SQL directly in services would spread schema knowledge and make query costs harder to see.
