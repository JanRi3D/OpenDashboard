# 0015 — New, project-neutral application id

- Status: Accepted. **The exact value is still open.**
- Date: 2026-12-15
- Blueprint: question Q7

## Context

The project skeleton uses the application id `me.ri3d.dashboard`. An application id cannot be changed after release without the result being a different app to Android. The project is intended as a community project, and the new launcher should be installable beside any earlier version.

## Decision

The launcher gets a new application id that is not tied to one person and differs from the skeleton's.

- Preferred: `org.opendashboard.launcher`, **if the project controls the `opendashboard.org` domain.**
- Otherwise: `me.ri3d.opendashboard`.

The Kotlin package namespace follows the application id. The provider SDK's intent actions and the theme and module id prefix (`org.opendashboard.…` in the blueprint's examples) follow the same choice.

Phase 0 spike code uses throwaway ids and does not depend on this.

## Open

Which of the two values applies. It must be settled before the first build that is given to anyone else, at the latest in Phase 2.

## Alternatives considered

- **Keeping `me.ri3d.dashboard`:** no rename needed, but it may collide with an earlier installation and names the project after one person.

## Consequences

- The skeleton's namespace and application id are replaced when the launcher module is set up for real.
- Using a domain-based id for a domain the project does not control would be a lasting inconvenience, which is why the preferred value is conditional.
