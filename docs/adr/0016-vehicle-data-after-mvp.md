# 0016 — Real vehicle data after the MVP

- Status: Accepted
- Date: 2026-12-15
- Blueprint: question Q5 ([roadmap](../blueprint/05-roadmap.md))

## Context

The reference design is rich in vehicle data. Real vehicle data depends on an integration with one car's undocumented signal service, which is the least predictable work in the project. The first acceptance test in the brief does not involve vehicle data; it proves the format, the engine, both painters, the round trip and safe failure.

## Decision

- The MVP (Phases 0 to 4) shows vehicle readings from **clearly marked demo data** only.
- The provider interface, provider management and the first real integration for the project owner's car arrive in Phase 6, after the launcher is complete for daily use without vehicle data (Phase 5).
- Phase 0 takes a read-only look at what the head unit's vendor service exposes, to inform later planning. It calls nothing.
- Optional, at the project owner's discretion: a read-only exploration of the car's signal service may run alongside Phase 2.
- Vehicle commands (climate and similar) come after read-only data and need separate approval per theme and provider.

## Alternatives considered

- **Vehicle integration first:** early visible progress in the owner's car, but the architecture would be shaped by one car before the general mechanism exists.
- **Vehicle integration inside the MVP:** would tie the first milestone to the least predictable work.

## Consequences

- Until Phase 6 the launcher in the car shows "not available" for vehicle modules unless demo mode is switched on.
- The data hub, key catalog and value status are built in the MVP with built-in providers, so Phase 6 adds a process boundary and not a redesign.
