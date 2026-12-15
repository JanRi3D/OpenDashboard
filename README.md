# OpenDashboard

A customisable Android launcher for car head units. Its interface is not built into the app: it comes from a theme package that a declarative theme engine turns into the home screen. Themes are designed in a browser-based editor, OpenDashboard Studio.

## Status

**Early. Nothing here is usable yet.**

The architecture and roadmap are agreed. The project is in Phase 0, which measures the riskiest assumptions before any product code is written.

| | |
|---|---|
| Plan | [docs/blueprint/](docs/blueprint/README.md) |
| Decisions | [docs/adr/](docs/adr/README.md) |
| Current phase | [Phase 0 plan](docs/blueprint/06-phase-0-plan.md) |

## Repository

| Path | Content |
|---|---|
| `app/` | The launcher application. Currently an empty skeleton. |
| `spikes/` | Disposable measurement code for Phase 0. Removed when Phase 1 starts. |
| `docs/` | Blueprint, decision records, reports. |

The full intended structure is described in the [blueprint](docs/blueprint/04-engineering.md#12-proposed-structure). Modules are added in the phase that fills them.

## Building

Requirements: a JDK (Gradle provisions the version it needs) and the Android SDK with platform 36.1. Set `ANDROID_HOME` or create a `local.properties` file with `sdk.dir`.

```
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

The launcher supports Android from version 4.1 (API 16). It therefore uses no current AndroidX or Material library; see [decision record 0001](docs/adr/0001-minimum-android-api-16.md).

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).

## Licence

Apache License 2.0. See [LICENSE](LICENSE). Third-party fonts and artwork keep their own licences, which are shipped next to them.
