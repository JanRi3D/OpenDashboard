# Contributing

The project is at the very beginning. Until the first public alpha (milestone M1 in the [roadmap](docs/blueprint/05-roadmap.md)), the structure changes quickly and larger contributions are best discussed in an issue first.

## Before you start

- Read the [blueprint](docs/blueprint/README.md) and the [decision records](docs/adr/README.md). They explain why the project is built the way it is.
- A change that contradicts a decision record needs a new record that supersedes the old one, with the alternatives considered. Records are never rewritten.

## Rules that are easy to break by accident

- **The launcher runs on Android 4.1.** Every runtime dependency of the launcher must run on API 16, be small, and have a written reason. The default answer to a new dependency is no. Current AndroidX and Material libraries do not qualify.
- **Images in the launcher's resources must be PNG or JPEG.** Android before 4.3 cannot decode WebP with transparency.
- **Themes contain no code.** The theme format is data: documents and approved asset types.
- **No vehicle-specific code in the launcher.** The code in `app/` must not refer to `integrations/`, only to the interface. The OBD reader is packed into the same APK but is a source like any other. Data from one particular car comes from a separate app ([how to write one](docs/car-data-apps.md)) in its own repository.
- **The APK stays small.** Look at the size of the release build before and after a change. Nothing that only tests or the Studio need belongs into it, invented values least of all.
- **The interface to car data apps only grows.** What is in `Contract.kt` and the AIDL files keeps its number and meaning; other people's apps rely on it.
- **The Studio does not interpret themes.** Whatever it draws, measures or evaluates comes from the engine. Otherwise the preview and the car drift apart.
- **The [theme guide](docs/theme-guide.md) names what is on the screen.** A browser test follows its first section step by step. Whoever renames something in the Studio changes the guide as well. The same test draws the guide's picture again if `STUDIO_GUIDE_PICTURE` names a file for it.
- **A format feature must work in both painters** (Android and browser) and comes with conformance fixtures.

## Building and testing

```
./gradlew :engine:jvmTest :engine:jsNodeTest
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew :provider-sdk:testDebugUnitTest :integrations:obd:testDebugUnitTest
./gradlew :engine:jsNodeProductionLibraryDistribution
cd studio && npm ci && npm test && npm run build && npm run e2e
```

After an intended change to what the engine draws, `./gradlew :engine:jvmTest -Pod.update` writes the reference frames anew. The difference belongs into the review.

Lint errors fail the build. Do not add a lint baseline to hide them.

## Sign-off

Contributions are accepted under the [Developer Certificate of Origin](https://developercertificate.org/). Add a sign-off line to every commit:

```
git commit -s
```

By signing off you state that you wrote the change or otherwise have the right to submit it under the project's licence, Apache-2.0. There is no contributor licence agreement.

## Third-party material

Fonts, icons and images must come with a licence that allows redistribution. Put the licence text next to the asset and name the source.

## Head-unit data

Raw dumps from real devices can contain serial numbers, network addresses and lists of installed apps. Keep them in `device-dumps/`, which is excluded from version control, and put only what is needed into reports.
