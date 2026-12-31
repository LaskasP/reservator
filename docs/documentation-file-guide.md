# Documentation File Guide

This inventory explains why every Markdown file exists, who consumes it, when it should change, and when it may be removed. Its purpose is to keep documentation intentional rather than accumulating files because they look useful.

## Retention rules

Every document must have:

1. A named consumer.
2. One distinct responsibility.
3. A clear update trigger.
4. A retention decision.

Prefer links over copied text. If two files become authoritative for the same fact, merge them or choose one source of truth. Temporary planning files must be deleted or archived after their external replacement becomes authoritative.

## Root files

| File | Consumer and usage | Value added | Update and retention |
|---|---|---|---|
| [README.md](../README.md) | Developers operating the current application; setup, run, test, and API-documentation instructions. | Answers how to use the repository today without mixing in target-domain design. | Update when commands, dependencies, runtime behavior, or operational setup changes. Keep permanently. |
| [AGENTS.md](../AGENTS.md) | Coding agents and contributors before any repository change. | Enforces structure, TDD, exception, migration, documentation, Git, and completion rules. | Change only when repository-wide working rules change. Keep concise and permanent; do not duplicate domain explanations here. |
| [CONTEXT.md](../CONTEXT.md) | Engineering skills and agents that need a fast domain bootstrap. | Routes readers to canonical vocabulary, domain contracts, ADRs, and implementation status. | Update only when the documentation layout or top-level module/domain summary changes. Keep while context-aware skills are used. |

## Wiki entry points and vocabulary

| File | Consumer and usage | Value added | Update and retention |
|---|---|---|---|
| [docs/index.md](index.md) | Humans and agents entering the domain wiki. | Provides one reading order and prevents broad file searching. | Update whenever a durable documentation section is added, moved, or removed. Keep permanently. |
| [docs/documentation-file-guide.md](documentation-file-guide.md) | Maintainers auditing documentation usefulness and bloat. | Records ownership, purpose, update triggers, and deletion rules for every Markdown file. | Update in the same change that adds or removes a Markdown document. Keep while this documentation set exists. |
| [docs/glossary.md](glossary.md) | Code, tests, APIs, PRDs, issues, and agents. | Prevents vocabulary drift back to Vendor, generic Court, BOOKED, or username ownership. | Update only when canonical domain language changes. Keep as the single terminology authority. |

## Agent workflow configuration

These files exist because the configured engineering skills read fixed locations. If the repository stops using those skills, remove the Agent skills block from AGENTS.md and these three files together.

| File | Consumer and usage | Value added | Update and retention |
|---|---|---|---|
| [docs/agents/issue-tracker.md](agents/issue-tracker.md) | to-prd, to-issues, triage, and related publishing skills. | Tells automation that GitHub Issues in LaskasP/reservator is authoritative and how to operate it. | Update when the issue tracker or publication workflow changes. Conditional but currently used. |
| [docs/agents/triage-labels.md](agents/triage-labels.md) | Triage and issue-publication skills. | Maps workflow states to actual repository label names and prevents duplicate label vocabularies. | Update when GitHub labels change. Conditional but currently used. |
| [docs/agents/domain.md](agents/domain.md) | Diagnose, TDD, architecture, triage, and issue skills. | Tells agents which domain documents to read and which legacy terms to avoid. | Update when the domain documentation layout changes. Conditional but currently used. |

## Architecture Decision Records

ADRs explain why a consequential choice was made. They are not behavior manuals. When a decision changes, add a superseding ADR rather than silently rewriting history.

The [architecture guide](architecture.md) is the code map for contributors onboarding to the project. Keep it current when module responsibilities, service boundaries, or cross-cutting infrastructure change. Retain it as the architecture entry point.

| File | Consumer and usage | Value added | Update and retention |
|---|---|---|---|
| [ADR-0001: Modular monolith](adr/0001-use-a-modular-monolith.md) | Architects and implementers deciding deployment and module interaction. | Prevents premature microservices and internal HTTP calls. | Keep permanently; supersede if the deployment model changes. |
| [ADR-0002: Owned scheduling model](adr/0002-own-the-scheduling-model.md) | Scheduling and calendar implementers. | Explains why Reservator owns weekly schedules and overrides instead of adopting a general calendar engine. | Keep permanently; supersede if calendar ownership changes. |
| [ADR-0003: Domain modules](adr/0003-separate-domain-modules.md) | Module and persistence implementers. | Defines identity, catalog, and reservation ownership and prevents circular dependencies. | Keep permanently; supersede if module boundaries change. |
| [ADR-0004: Venue time zones and UTC instants](adr/0004-use-venue-time-zones-and-utc-instants.md) | API, scheduling, migration, and test implementers. | Preserves the reasoning behind local calendar rules and unambiguous stored instants. | Keep permanently; supersede if the time model changes. |
| [ADR-0005: Resource-row locks](adr/0005-use-resource-row-locks.md) | Reservation and concurrency implementers. | Documents the cross-instance overlap-protection strategy and rejected alternatives. | Keep permanently; supersede if exclusion constraints, queues, or another authority replaces locking. |
| [ADR-0006: Shared-schema tenancy](adr/0006-use-shared-schema-multi-tenancy.md) | Authorization, repository, migration, and operations implementers. | Explains tenant isolation, organization scoping, and composite foreign keys. | Keep permanently; supersede if schemas or databases become tenant-specific. |
| [ADR-0007: Customer scope](adr/0007-resolve-customer-organization-scope.md) | Customer query and command implementers. | Defines how flat customer URLs establish tenant scope. | Keep permanently. Supersede if the scope resolution model changes. |
| [ADR-0008: Reservation writes](adr/0008-coordinate-reservation-writes.md) | Booking, scheduling, and block implementers. | Defines lock order across retry keys, customer limits, venues and resources. | Keep permanently. Supersede if concurrency rules change. |
| [ADR-0009: Feature repositories](adr/0009-use-feature-repositories.md) | Feature and persistence implementers. | Defines repository boundaries, the JPA default and when explicit SQL is justified. | Keep permanently. Supersede if persistence policy changes. |

## Domain behavior contracts

These files describe accepted target behavior. Code, tests, OpenAPI, and the relevant contract must change together when a slice implements or revises that behavior.

| File | Consumer and usage | Value added | Update and retention |
|---|---|---|---|
| [Domain model](domain/domain-model.md) | All domain implementers. | Defines entity/module ownership and relationships without tying them to JPA structure. | Update when ownership, core concepts, or relationships change. Keep permanently. |
| [Reservation lifecycle](domain/reservation-lifecycle.md) | Reservation API, service, audit, and test implementers. | Makes statuses, transitions, actors, deadlines, history, and attendance explicit. | Update whenever lifecycle behavior changes. Keep permanently. |
| [Availability and scheduling](domain/availability-and-scheduling.md) | Scheduling, availability, time-zone, and conflict implementers. | Defines the authoritative availability algorithm and time semantics. | Update whenever scheduling or availability behavior changes. Keep permanently. |
| [Access and audit](domain/access-and-audit.md) | Security, tenancy, staff operations, and audit implementers. | Defines roles, organization isolation, audit scope, and operational visibility. | Update whenever permissions, tenancy, or audit behavior changes. Keep permanently. |

## HTTP and integration contracts

| File | Consumer and usage | Value added | Update and retention |
|---|---|---|---|
| [HTTP API contract](api/http-api-contract.md) | Controller, client, OpenAPI, and integration-test implementers. | Centralizes versioning, command endpoints, time representation, pagination, and module/HTTP boundaries. | Update when public API conventions change. Keep permanently. |
| [API errors](api/errors.md) | Backend and web/mobile client implementers. | Provides one RFC 9457 shape and stable code/status registry so clients never parse prose. | Register an error before exposing it; remove only with an API-version change. Keep permanently. |
| [Idempotency](api/idempotency.md) | Command, persistence, retry, and client implementers. | Defines how retrying a write converges on one result and how keys are scoped and retained. | Update when command coverage, storage, or retention changes. Keep permanently. |

## Product scope and delivery tracking

| Document | Purpose |
|---|---|
| [Project catch-up](project-catch-up.md) | Summarizes the delivered workflow and how to verify it. |
| [Reservation engine PRD](reservation-engine-prd.md) | Preserves the accepted MVP scope and original user stories. |
| [GitHub Issues](https://github.com/LaskasP/reservator/issues) | Tracks planned and completed work, acceptance criteria, and dependencies. |
| [Deferred work](https://github.com/LaskasP/reservator/issues/15) | Preserves the ideas deferred from the MVP. |
