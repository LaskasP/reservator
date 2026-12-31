# Reservator Context

Reservator is a modular-monolith reservation application whose target MVP supports organizations, venues, independently bookable resources, multiple data-defined sports, configurable availability, holds, confirmations, privileged operations, audit history, and attendance follow-up.

## Canonical domain context

- Start with `docs/index.md` for the wiki map and implementation-status warning.
- Use `docs/glossary.md` for canonical vocabulary.
- Read the relevant behavioral contract under `docs/domain/`.
- Read relevant accepted decisions under `docs/adr/`.
- Use [GitHub Issues](https://github.com/LaskasP/reservator/issues) for planned, completed, and deferred work.

The target modules are `identity`, `catalog`, and `reservation`. The current code predates parts of the accepted target design, so do not silently treat a wiki decision as already implemented.
