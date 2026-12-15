# 0001 — Support Android from API 16

- Status: Accepted
- Date: 2026-12-15
- Blueprint: D1, question Q1 ([architecture 1.1](../blueprint/01-architecture.md#11-the-constraint-that-decides-most-of-it))

## Context

The first target device is an ADAYO head unit running Android 4.2.2 (API 17) at 1920 × 720. The project owner confirmed this on 15 December 2026. Many head units in daily use run similarly old Android and never receive updates.

A check during planning showed that the current toolchain (Android Gradle Plugin 9.3.3, built-in Kotlin) still builds an app with `minSdk 16` that installs and runs on Android 4.1.2, provided the app uses no current AndroidX or Material library ([engineering 1.1](../blueprint/04-engineering.md#11-toolchain-check)).

## Decision

The launcher's minimum is API 16.

Platform features that old Android lacks are modelled as **capabilities**. A theme states which capabilities it requires and which it merely uses. A missing optional capability degrades visibly ("not available"); it is never faked.

## Alternatives considered

- **API 21.** Would allow Flutter, media sessions and platform letter spacing. Rejected because it excludes the first user's device.
- **API 23 or newer.** Would allow current AndroidX and Jetpack Compose. Rejected for the same reason.

## Consequences

- No Compose, Flutter, WebView rendering or current AndroidX in the launcher (see 0002).
- The engine implements what the platform lacks: letter spacing, fixed-width digits, vector paths, date and time formatting (see 0009).
- Media titles and notifications are unavailable or reduced on the oldest devices.
- Network features need a bundled TLS configuration and certificate store on Android 4.x.
- Instrumented tests cannot use current AndroidX test libraries on API 16.
- The app should stay within a single dex file; several dex files slow every start on Android 4.x.

## Revisit when

The reference head unit is retired, or usage shows that no supported device runs below API 21.
