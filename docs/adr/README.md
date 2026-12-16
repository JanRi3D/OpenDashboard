# Decision records

One file per architectural decision. Each states the context, the decision, the alternatives that were considered and the consequences. The full argument is in the [blueprint](../blueprint/README.md); these records are the short, binding form.

A decision is changed by adding a new record that supersedes the old one, never by rewriting history.

| # | Decision | Status | Blueprint |
|---|---|---|---|
| [0001](0001-minimum-android-api-16.md) | Support Android from API 16 | Accepted | D1, Q1 |
| [0002](0002-own-scene-renderer.md) | Own scene renderer on `android.graphics.Canvas` | Accepted | D2 |
| [0003](0003-shared-engine-kotlin-multiplatform.md) | Shared engine in Kotlin Multiplatform | Accepted, pending Phase 0 spike 0.2 | D3, Q2 |
| [0004](0004-studio-stack.md) | Studio stack | Accepted | D4 |
| [0005](0005-theme-format.md) | Theme format: declarative documents in a ZIP, no code | Accepted | D5 |
| [0006](0006-extension-model.md) | Extensions as declarative modules and provider apps | Accepted | D6, Q3 |
| [0007](0007-fixed-system-screens.md) | System screens have a fixed structure | Accepted; demo badge superseded by 0027 | D7, Q4 |
| [0008](0008-layout-model.md) | Layout by constraint boxes, containers and screen classes | Accepted | D8 |
| [0009](0009-engine-owned-text-layout.md) | Engine-owned text layout, bundled fonts | Accepted, pending Phase 0 spike 0.3; "no kerning" superseded by 0018 | D9 |
| [0010](0010-immutable-themes-and-overlay.md) | Immutable themes, personal changes as an overlay | Accepted | D10 |
| [0011](0011-data-keys-and-value-status.md) | Short data keys defined against VSS; every value has a status | Accepted; simulated sources superseded by 0027 | D11 |
| [0012](0012-files-first-live-link-later.md) | Files first, live link later | Accepted | D12 |
| [0013](0013-licence-apache-2.md) | Licence: Apache-2.0 | Accepted | D13, Q6 |
| [0014](0014-one-repository.md) | One repository; car integrations separate | Accepted | D14 |
| [0015](0015-application-identity.md) | New, project-neutral application id | Accepted; exact value open | Q7 |
| [0016](0016-vehicle-data-after-mvp.md) | Real vehicle data after the MVP | Accepted; demo data superseded by 0027 | Q5 |
| [0017](0017-mvp-acceptance.md) | How the MVP is accepted | Accepted; tolerance set in Phase 0 | Q8 |
| [0018](0018-pair-kerning-from-format-version-1.md) | Pair kerning in the engine from format version 1 | Accepted | D9 |
| [0019](0019-text-drawn-by-the-platform-for-now.md) | Characters are drawn by the platform, one at a time, for now | **Provisional**, waits for session B | D9 |
| [0020](0020-launcher-runtime-without-service.md) | The launcher's runtime is one object in the process | **Provisional**, for review; "images in the launcher's process" superseded by 0023 | |
| [0021](0021-replaced-theme-stays-as-fallback.md) | An update replaces a theme; the version in use stays as the fallback | **Provisional**, for review | D10 |
| [0022](0022-personal-choices-travel-apart.md) | Apps chosen in the Studio travel apart from the theme | **Provisional**, for review | D10 |
| [0023](0023-pictures-decoded-in-an-isolated-process.md) | Pictures from outside are decoded in an isolated process | **Provisional**, for review | |
| [0024](0024-weather-from-open-meteo.md) | Weather comes from Open-Meteo, and only if the user chooses a place | **Provisional**, for review | |
| [0025](0025-car-data-apps.md) | How car data apps and the launcher work together | **Provisional**, for review; what ships here superseded by 0027 | D6 |
| [0026](0026-module-files-and-screen-differences.md) | Module files, settings of modules, and what differs per screen | **Provisional**, for review | D6, D8 |
| [0027](0027-one-apk-without-demo-data.md) | One APK with the OBD reader inside, and no demo data | **Provisional**, for review | D6 |

Records 0001 to 0017 were agreed by the project owner on 15 December 2026. Record 0018 was agreed the same day, after the first Phase 0 measurements. Records 0019 to 0027 were written while building and have **not** been agreed yet; they say what the code does now and what speaks against it.
