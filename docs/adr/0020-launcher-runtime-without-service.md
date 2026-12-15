# 0020 — The launcher's runtime is one object in the process

- Status: Provisional. Chosen while building, open for review
- Date: 2026-12-15
- Deviates from: [architecture, sections 3.1 to 3.4](../blueprint/01-architecture.md#3-launcher-architecture), which names a bound `HubService`, an image decoder in an isolated process and a cache of compiled scenes

## Context

The blueprint planned three parts whose need had not been measured. A service was to keep data and provider connections alive across activities. An isolated process was to decode images of unknown origin. A cache was to shorten the start.

## Decision

- One object, created with the application, holds the data, the profile, the themes and one worker thread. Activities use it directly. Nothing outside the process needs it yet, so there is no service.
- Images are decoded in the launcher's process. Before that the package reader checks type and dimensions, and a theme is drawn completely once before it can be used.
- Themes are read and compiled at every start. No cache.

## Alternatives considered

- **As planned:** more parts, each with its own failures on a firmware nobody has examined, without a measured benefit.

## Consequences

- Less code and no binding at start. The object lives as long as the process, which is what the service would have achieved as well.
- **A flaw in Android's image decoder is reachable from a theme file.** On Android 4.x such flaws are known and will not be fixed. Until the isolated decoder exists, themes should come from people the user trusts; the guide says so. It has to be built before there is a gallery (Phase 9).
- Providers (Phase 6) are separate apps and will need a connection that outlives an activity. That is the time to reconsider the service.
- Whether a cache is needed is decided by the start time on the head unit. Diagnostics shows how long the theme took to load.
