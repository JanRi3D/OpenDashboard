# 0023 — Pictures from outside are decoded in an isolated process

- Status: Provisional. Chosen while building, open for review
- Date: 2026-12-16
- Supersedes: [0020](0020-launcher-runtime-without-service.md), the point "images are decoded in the launcher's process". The rest of 0020 stands
- Details: [architecture, section 3.2](../blueprint/01-architecture.md#3-launcher-architecture)

## Context

Android 4.x has known flaws in how it decodes pictures, and they will not be fixed. A theme file, a backup or a picture the user chooses could use one. In the launcher's process such a picture would have all the rights of the launcher.

## Decision

- A service in a process of its own (`isolatedProcess`) decodes every picture that did not come with the app: those of installed themes, those the user chooses for apps and shortcuts, and those in a backup. An isolated process has no permissions, no network and no access to files.
- The picture goes there through one pipe, and plain pixels come back through another. The launcher checks their size before it uses them.
- The launcher stores the result as a picture it has written itself. Only this copy is opened afterwards, also after a restart.
- The process ends after use. If it crashes or does not answer within 15 seconds, the picture is left out and the import says so. The launcher goes on.
- Pictures that come with the app are decoded directly.

## Alternatives considered

- **An own PNG and JPEG decoder in Kotlin:** safe as well and the same everywhere, but slow on the head unit, and a lot of code for one purpose.
- **Only checking the header, as before:** finds wrong sizes, but not a file made to exploit a flaw.

## Consequences

- A flaw in the picture decoder no longer reaches the launcher's rights. Flaws of the system that lead out of an isolated process remain possible.
- Opening a theme for the first time takes longer by the start of one process. On the emulators that was well below a second; on the head unit it has not been measured.
- Fonts are not covered. The engine reads their tables itself, but the platform draws with them ([0019](0019-text-drawn-by-the-platform-for-now.md)).
