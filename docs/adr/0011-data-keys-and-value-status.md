# 0011 — Short data keys defined against VSS; every value has a status

- Status: Accepted
- Date: 2026-12-15
- Blueprint: D11 ([architecture 5](../blueprint/01-architecture.md#5-data-binding-and-actions))

## Context

Themes must be independent of where data comes from. Vehicle data on aftermarket head units has no standard: units, sign conventions and availability differ per car and firmware. The launcher must remain fully usable with no vehicle integration and must never show invented values outside a marked demo mode.

## Decision

- Themes refer to data by short dotted **keys**, for example `system.time`, `media.title`, `vehicle.speed`, `vehicle.fuel.level`.
- A machine-readable **catalog** in the specification defines each key's type, canonical unit, valid range, meaning and maximum update rate. Code for both the launcher and the Studio is generated from it.
- For every vehicle key the catalog names the matching signal of COVESA's Vehicle Signal Specification, so integration authors have an exact definition. Themes never see VSS paths.
- Keys outside the catalog live in a provider's own namespace: `ext.<provider>.<name>`.
- A key never resolves to a bare value. It resolves to a status (`ok`, `loading`, `stale`, `unavailable`, `unsupported`, `denied`, `error`), a value when there is one, a timestamp and a source, including a flag for simulated sources.
- Values are stored in canonical units. Display units follow the user's settings through formatting functions.
- Subscriptions follow what is visible. Each key has a maximum rate. Only the latest value per key is kept between frames.
- When any simulated source is active, the launcher draws a fixed demo badge that themes cannot hide.

## Alternatives considered

- **VSS paths directly in themes:** exact but long and unfriendly for designers.
- **Free-form keys without a catalog:** easy at first; themes and integrations would stop agreeing on meaning and units.
- **Bare values with special numbers for "missing":** leads to dashboards that show zero for "unknown".

## Consequences

- Extending the catalog is a specification change with review.
- Providers must convert to canonical units and may be rejected value by value if they do not.
- "Not on this car" is a first-class, styleable state.
