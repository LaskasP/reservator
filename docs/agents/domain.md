# Domain Documentation

This is a single-context repository.

## Before exploring or changing behavior

1. Read `CONTEXT.md`.
2. Read `docs/index.md` and `docs/glossary.md`.
3. Read the relevant behavioral contracts under `docs/domain/`.
4. Read ADRs under `docs/adr/` that affect the work.
5. Check [GitHub Issues](https://github.com/LaskasP/reservator/issues) for delivery status and verify runtime behavior against tests and OpenAPI.

## Vocabulary

Use the exact terms defined in `docs/glossary.md` in issue titles, PRDs, implementation plans, tests, APIs, and code. Do not drift back to avoided legacy terms such as `Vendor`, generic `Court`, `BOOKED`, or reservation `username`.

If a required concept is absent, do not invent competing terminology. Record the gap and resolve it in the domain wiki.

## Architecture decisions

Surface any proposal that contradicts an accepted ADR instead of silently overriding it. Name the conflicting ADR and explain why it may need to be superseded. Changed decisions require a new or superseding ADR plus updates to affected domain documents.
