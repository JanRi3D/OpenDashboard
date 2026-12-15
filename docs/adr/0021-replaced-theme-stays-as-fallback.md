# 0021 — An update replaces a theme; the version in use stays as the fallback

- Status: Provisional. Chosen while building, open for review
- Date: 2026-12-15
- Details: [0010](0010-immutable-themes-and-overlay.md), which says that an update replaces the package

## Context

Whoever works on a theme in the Studio brings the same theme to the car again and again. If every file were added to the list, the list would fill with copies. If the new file simply overwrote the old one, the launcher would have nothing to go back to when the new one fails on the device.

## Decision

- A package with the id of an installed theme takes its place in the list, whatever its version number.
- The version that was on the screen until then stays on the disk, is not listed, and is what the launcher returns to if the new one fails. The next update of the same theme removes it.
- The user's own changes belong to the theme's id and stay.

## Alternatives considered

- **Keep all versions:** clear, but the user has to clean up.
- **Replace only by a higher version number:** somebody who forgets to raise it would see no change and not know why.

## Consequences

- At most one more package per theme on the disk.
- Two different themes with the same id push each other out. The Studio therefore gives every new project an id of its own.
