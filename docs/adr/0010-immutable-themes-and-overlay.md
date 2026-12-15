# 0010 — Immutable themes, personal changes as an overlay

- Status: Accepted
- Date: 2026-12-15
- Blueprint: D10 ([theme format 9.3](../blueprint/02-theme-format.md#93-updates-and-personal-changes))

## Context

Users change things on the head unit: which module sits in a slot, which app a shortcut opens, which palette and accent are active. Themes are also updated by their authors, shared with others, and must be resettable. If on-device changes were written into the theme, updates would overwrite them and sharing would leak personal assignments.

## Decision

- An installed theme package is never modified.
- Everything a user changes on the device is stored in the profile as an **overlay**: a list of changes addressed by stable node and slot ids.
- Node ids are part of a theme's contract. The Studio never regenerates them.
- A theme never names a user's apps directly for personal shortcuts. It names **app slots**; the profile stores which app fills each slot.
- Updating a theme replaces the package and re-applies the overlay. Entries whose node no longer exists are dropped and reported.
- "Reset this theme" deletes the overlay. "Restore default" activates the built-in theme, which is always present.
- Exporting "with my changes" bakes the overlay into a new theme with a new id.

## Alternatives considered

- **Editing the installed theme in place:** simplest, but updates, reset and sharing all become lossy or unsafe.
- **Copying the theme on first edit:** keeps the original, but cuts the copy off from updates.

## Consequences

- Updates, reset, backup, sync and sharing all reduce to handling two separate things: a package and a small overlay.
- Theme authors must treat ids as stable. Renaming an id is a breaking change for users of that theme.
- Personal assignments made in the Studio travel in a separate `local/` part of the package and are stripped when sharing.
