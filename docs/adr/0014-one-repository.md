# 0014 — One repository; car integrations separate

- Status: Accepted
- Date: 2026-12-15
- Blueprint: D14 ([engineering 1.2](../blueprint/04-engineering.md#12-proposed-structure))

## Context

Format, engine, launcher and Studio change together. A new format feature needs a specification change, engine code, fixtures for both painters, and usually a Studio panel.

## Decision

- One repository holds the specification, the engine, the launcher, the Studio, the default theme, the tools, the provider SDK, a sample provider and the documentation.
- The Gradle root stays at the repository root, so Android Studio opens the repository directly. The Studio is a pnpm workspace in `studio/`.
- Integrations for specific cars or head units live in **their own repositories**.
- Each part has its own version number: launcher, engine feature level, format major, provider interface, and later the link protocol.
- Every runtime dependency of the launcher must run on API 16, be small, and have a written reason.

## Alternatives considered

- **Separate repositories per product:** cleaner boundaries, but a single feature would span several pull requests that must land in order.
- **Car integrations in the main repository:** would tie their release rhythm and review to the core project, and place knowledge about undocumented vendor interfaces in the core.

## Consequences

- One pull request can carry a feature end to end.
- Continuous integration must build two toolchains (Gradle and pnpm).
- The provider SDK's interface is a public contract across repositories and needs careful versioning.
