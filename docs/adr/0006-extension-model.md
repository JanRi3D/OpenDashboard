# 0006 — Extensions as declarative modules and provider apps

- Status: Accepted
- Date: 2026-12-15
- Blueprint: D6, question Q3 ([architecture 4](../blueprint/01-architecture.md#4-module-and-plugin-architecture))

## Context

Third parties should be able to add modules and vehicle integrations without modifying the launcher. Head units often run Android versions that no longer receive security fixes, and they are slow to start.

## Decision

Three levels of extension:

1. **Declarative modules.** A component document with parameters, size rules and metadata, shipped inside a theme or as a module pack. Pure data. Previewable exactly in the Studio. The launcher's own module library is delivered this way.
2. **Providers.** Separate Android apps that offer data keys and commands over a published AIDL interface. They run in their own process with their own permissions, are enabled individually by the user, and are never trusted: every value is checked against the catalog.
3. **Externally drawn modules.** A later, separate investigation. If built, they render in their own process (Android app widgets, or an embedded surface on Android 11+).

No third-party code is ever loaded into the launcher process.

A new *primitive* (for example a map view) is a launcher release, announced as a capability that themes can require.

## Alternatives considered

- **In-process plugins** loaded as code: one faulty or hostile plugin could crash or compromise the launcher.
- **A scripting sandbox for modules:** start-up and memory cost, security surface, and a preview that no longer matches the car.

## Consequences

- Most "new module" requests are satisfied by level 1 or level 2 without a launcher release.
- Requests for genuinely new drawing abilities land on the core project.
- Providers must verify that their caller is an approved OpenDashboard build, otherwise other apps could send vehicle commands through them. The SDK includes this check.
