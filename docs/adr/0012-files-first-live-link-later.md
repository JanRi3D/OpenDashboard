# 0012 — Files first, live link later

- Status: Accepted
- Date: 2026-12-15
- Blueprint: D12 ([architecture 6](../blueprint/01-architecture.md#6-communication-between-studio-and-launcher))

## Context

The Studio and the launcher must exchange themes. A live connection is attractive but brings pairing, network and browser-security questions that should not block the first round trip.

## Decision

**First releases: files.**

- Studio to launcher: the `.odtheme` package, carried by USB stick, SD card, download or `adb`. The launcher scans known folders and USB mounts and accepts the file from a file manager.
- Launcher to Studio: any installed theme, including built-in ones, exported as `.odtheme`.
- Launcher to Studio: a **device snapshot** (`.oddevice`) with screen size and density, Android version, engine version and capabilities, installed apps with labels and small icons, and the data keys currently offered.

**Later: a live link.**

- The launcher runs a small web server on the local network, off by default and only while parked.
- It serves the Studio itself as static files, so the Studio always matches the launcher's engine and needs no internet.
- A WebSocket channel carries versioned messages: handshake, theme push, preview start and stop, screenshot request, data snapshot, install after confirmation on the head unit.
- Pairing by a code shown on the head unit; a session token; automatic switch-off; no message that can trigger a vehicle command.

## Alternatives considered

- **Live link from the start:** delays the first round trip for convenience.
- **A cloud relay between Studio and car:** needs servers, accounts and connectivity in the car.
- **A hosted Studio talking directly to the head unit:** browsers restrict secure pages from reaching plain local addresses.

## Consequences

- The first workflow involves carrying a file. That is acceptable for proving the architecture.
- The Studio must be buildable as a static bundle small enough to ship inside the APK.
- The Studio's core functions must work without secure-context browser features (see 0004).
