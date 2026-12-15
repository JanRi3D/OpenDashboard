# 0022 — Apps chosen in the Studio travel apart from the theme

- Status: Provisional. Chosen while building, open for review
- Date: 2026-12-15
- Details: [0010](0010-immutable-themes-and-overlay.md), last consequence, and [architecture 6.1](../blueprint/01-architecture.md#61-first-release-files)

## Context

The acceptance test asks for an installed app to be assigned to a shortcut in the Studio. Which apps somebody uses is neither part of a theme nor anyone else's business.

## Decision

- The choice is stored in the project as `local/apps.json`. The theme's own documents only name places.
- The Studio asks at each export whether the file is for the author's own car or for others. For others the folder `local/` is left out.
- The launcher shows the apps that are installed on the device and offers to take them over. The switch is on only if no choice of the user would be replaced.
- When the launcher saves a theme as a file, `local/` is left out.
- Anything wrong in the file is a warning. It never makes a theme unusable.

## Alternatives considered

- **Package names in the theme:** breaks on every other device, and gives away the author's apps.
- **A separate file next to the theme:** one more thing to carry to the car and to lose.

## Consequences

- The Studio knows the apps from the file the launcher saves under Diagnostics. The browser keeps a copy on that computer.
