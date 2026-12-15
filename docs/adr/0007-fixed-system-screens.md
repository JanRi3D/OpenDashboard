# 0007 — System screens have a fixed structure

- Status: Accepted
- Date: 2026-12-15
- Blueprint: D7, question Q4 ([architecture 3.4–3.5](../blueprint/01-architecture.md#34-activation-and-fallback))

## Context

The brief asks for everything to be customisable and also requires that a broken theme can never make the launcher unusable. Both cannot hold for the screens through which a user repairs a broken theme.

## Decision

The following are owned by the launcher and cannot be rearranged, removed or covered by a theme:

- Settings, theme manager, slot editor ("Edit Home"), app and action pickers;
- permission prompts, the warning overlay, the demo badge;
- the system menu opened by a reserved gesture;
- the rescue screen, which uses plain Android widgets and no theme engine.

They take colours, fonts, radii and motion from the active theme's tokens, so they look like part of the theme.

The **Apps page** remains themeable. The launcher keeps a built-in app list reachable from the system menu and the rescue screen.

A theme is accepted only if the app list and the system settings are reachable from its start page through its own controls.

## Alternatives considered

- **Everything themeable:** a faulty theme could remove the way back.
- **Unstyled native system screens:** safe, but visually foreign to every theme.

## Consequences

- Designers cannot restyle the structure of Settings or the theme manager.
- The system screens are built as documents inside the APK and rendered by the same engine, which also exercises the engine. The rescue screen is the exception by design.
- The exact reserved gesture is chosen after testing on real touch panels.
