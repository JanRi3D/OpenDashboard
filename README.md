# OpenDashboard

A customisable Android launcher for car head units. Its interface is not built into the app: it comes from a theme package that a declarative theme engine turns into the home screen. Themes are designed in a browser-based editor, OpenDashboard Studio.

## Status

**Alpha, not yet tried on a head unit.** Launcher, three themes and Studio work together on emulators with Android 4.1 and Android 17. Whether the launcher can be the home screen of a real head unit, and whether it is fast enough there, has not been measured. It can read OBD-II adapters, which has only been tried with a simulated car; other apps can add what they know about a car.

**Do not rely on it while driving.** The instruments of the car are the ones to trust.

It contains no advertising and no tracking. It uses the internet only for the weather, and only after you have chosen a place ([details](docs/guide.md#2-set-it-up)).

The theme format is not frozen: themes made now may need changes later.

| | |
|---|---|
| Use it | [Guide](docs/guide.md) |
| Open the Studio | https://janri3d.github.io/OpenDashboard/ |
| Design a theme | [Theme guide](docs/theme-guide.md) |
| What works, what has not been verified | [Alpha report](docs/reports/alpha.md) |
| Plan and decisions | [Blueprint](docs/blueprint/README.md), [decision records](docs/adr/README.md) |
| Connect a car, or write an app for one | [Guide](docs/guide.md#4-connect-your-car), [for authors](docs/car-data-apps.md) |
| Theme format | [Specification](spec/README.md) (draft) |

## Repository

| Path | Content |
|---|---|
| `app/` | The launcher. Its own screens are a theme as well, in `app/src/main/system/` |
| `engine/` | The theme engine, shared by the launcher and the Studio (Kotlin Multiplatform: JVM and JavaScript) |
| `studio/` | OpenDashboard Studio: the editor (`apps/studio`), its logic (`packages/studio-core`) and the browser's painter (`packages/painter-canvas`) |
| `provider-sdk/` | The interface between the launcher and car data apps, and the library to write one |
| `integrations/` | Where car data comes from: `obd` reads ELM327 adapters and GPS. It is built into the launcher's APK and runs in its own process |
| `themes/` | The default theme, Minimal Black, and two examples of a different character: Night Flight and Classic Dials |
| `tools/` | `odtheme`, which checks and packs themes, and the scripts that make the test fonts and shrink the built-in ones |
| `spec/` | The theme format specification and the fixtures the tests read |
| `spikes/` | Disposable measurement code for Phase 0. Removed once the head-unit sessions are done |
| `docs/` | Guide, blueprint, decision records, reports |

## Building

Requirements: a JDK (Gradle provisions the version it needs), the Android SDK with platform 36.1, and Node.js (version 26 is the one it is built and tested with). Set `ANDROID_HOME` or create a `local.properties` file with `sdk.dir`.

The launcher:

```
./gradlew :app:assembleDebug
```

`:app:assembleRelease` makes the small one, about 350 KB. It contains everything: launcher, default theme and OBD reader.

The Studio. The first line builds the engine it uses:

```
./gradlew :engine:jsNodeProductionLibraryDistribution
cd studio
npm ci
npm run dev
```

`npm run build` writes the Studio as static files to `studio/apps/studio/dist`. GitHub publishes them after every push ([workflow](.github/workflows/pages.yml)). Tests and lint are described in [CONTRIBUTING.md](CONTRIBUTING.md#building-and-testing).

A theme from the command line:

```
./gradlew :tools:odtheme-cli:installDist
tools/odtheme-cli/build/install/odtheme/bin/odtheme check themes/minimal-black
```

The launcher supports Android from version 4.1 (API 16). It therefore uses no current AndroidX or Material library; see [decision record 0001](docs/adr/0001-minimum-android-api-16.md).

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).

## Licence

Apache License 2.0. See [LICENSE](LICENSE). Third-party fonts and artwork keep their own licences, which are shipped next to them.
