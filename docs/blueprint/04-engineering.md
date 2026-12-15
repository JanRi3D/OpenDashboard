# 04 — Engineering: repository, performance, security, limits, testing

Status: **agreed on 15 December 2026.** Terms are defined at the top of [01-architecture.md](01-architecture.md).

## 1. Repository

### 1.1 Toolchain check

Before recommending Android 4.1 as the floor, I checked on this machine (15 December 2026) whether today's build tools still produce apps for it. The repository was not modified; the probe was built in a temporary folder.

| Check | Result |
|---|---|
| The project skeleton exactly as committed: `minSdk 16`, Android Gradle Plugin 9.3.3, Gradle 9.5, AppCompat 1.8.0, Material 1.14.0, core-ktx 1.19.1 | **Does not build.** Material 1.14.0 declares a minimum of API 23, so the manifest merger refuses `minSdk 16`. Separately, core-ktx 1.19.1 requires compiling against API 37 while the project compiles against 36.1. |
| A copy with all AndroidX and Material dependencies removed, a platform theme, and one small Kotlin activity | **Builds.** The APK reports `minSdkVersion 16`, contains a single dex file and is 0.9 MB as an unshrunk debug build. |
| That APK on the Android 4.1.2 emulator already set up on this machine (API 16) | **Installs and runs.** The activity starts, stays in the foreground, and the log shows no fatal error. |
| Not checked yet | The real head unit; coroutines and a JSON library on the old runtime; a shrunk release build; a Kotlin Multiplatform module. These are Phase 0 tasks. |

Conclusions:

- The current toolchain still targets Android 4.1, **provided the launcher uses no current AndroidX or Material library**. This matches decision D2, which does not need them.
- The skeleton's dependency block and theme resources must be replaced in Phase 0 before anything else builds.
- Instrumented tests cannot use current AndroidX test libraries on API 16. Phase 0 decides between pinned old versions and a small custom runner.

### 1.2 Proposed structure

One repository for format, engine, launcher and Studio. They change together, and one pull request can then carry a format change with its engine code, both painters' fixtures and the Studio's panel.

```
OpenDashboard/
├── spec/                        source of truth
│   ├── format/                  theme format specification and JSON Schemas
│   ├── catalog/                 data keys and actions, machine-readable; code is generated from it
│   ├── fixtures/                conformance themes, data snapshots, expected display lists
│   └── golden/                  reference images per fixture and painter
├── engine/                      Kotlin Multiplatform, JVM + JS, no platform APIs
│   ├── model/                   document types, JSON reading, source positions
│   ├── validate/                package checks, schema, meaning, migrations
│   ├── expr/                    expression parser and evaluator
│   ├── layout/                  boxes, containers, screen classes, text layout, font tables
│   ├── scene/                   compile, display list, layers, hit test, animation timing
│   ├── simulator/               demo scenarios
│   └── npm/                     packaging of the JS build with TypeScript typings
├── app/                         the launcher application (where the skeleton already is)
├── android/
│   ├── painter/                 display list → android.graphics
│   ├── runtime/                 layers, frame loop, input
│   ├── themes/                  theme manager, compile cache, fallback chain
│   ├── hub/                     data hub and action dispatcher
│   ├── providers/               built in: time, system, apps, media, location, weather, demo
│   ├── provider-sdk/            AIDL interface and helper library for external providers
│   ├── profile/                 profile store, app catalog
│   └── system-ui/               system screens and rescue screen
├── studio/                      pnpm workspace
│   ├── packages/studio-core/    document, commands, history, snapping
│   ├── packages/painter-canvas/ display list → Canvas 2D
│   └── apps/studio/             React shell
├── themes/
│   ├── minimal-black/           default theme source; packed into the APK at build time
│   └── examples/
├── integrations/
│   ├── demo-provider/           sample external provider
│   └── template/                starting point for integration authors
├── tools/
│   ├── odtheme-cli/             validate, pack, inspect; a JVM program using the engine
│   └── conformance/             runs fixtures through both painters and compares
├── docs/
│   ├── blueprint/               this plan
│   ├── adr/                     decision records
│   └── guides/                  user, theme author, integration author, contributor
├── .github/workflows/
├── build.gradle.kts, settings.gradle.kts, gradle/
└── LICENSE, CONTRIBUTING.md, README.md
```

Integrations for specific cars live in **their own repositories**. They have their own release rhythm, may carry knowledge about one manufacturer's undocumented interfaces, and must be able to exist without the core project's review capacity.

### 1.3 Conventions

- **Independent version numbers** for the launcher, the engine feature level, the format major, the provider interface and, later, the link protocol.
- **Decision records** in `docs/adr/`, one per decision, short, with the alternatives considered.
- **Dependency policy for the launcher:** every runtime dependency must run on API 16, be small, and have a reason written down. The default answer is no.
- **Default theme is built, not embedded by hand:** the build packs `themes/minimal-black/` with the same command-line tool community authors use.
- **Contributions:** sign-off on commits (Developer Certificate of Origin) rather than a contributor agreement. The licence is Apache-2.0 ([decision record 0013](../adr/0013-licence-apache-2.md)).

## 2. Performance

### 2.1 Budgets

Proposed targets for the head unit, to be confirmed or corrected by Phase 0 measurements. Stated as hypotheses, because I have not measured this device.

| Measure | Target |
|---|---|
| Process start to first correct frame | ≤ 1.5 s |
| Process start to interactive with live data | ≤ 2.5 s |
| Update of one value on screen | Within one frame; only the affected layer redraws |
| Press feedback and page transitions | No dropped frames on a static page |
| CPU when nothing changes | Near zero: no polling, no continuous redraw |
| Launcher memory in steady state | ≤ 80 MB including bitmaps |
| APK size | ≤ 10 MB including the default theme and font |

### 2.2 Techniques

| Area | Technique |
|---|---|
| Cold start | Themes are compiled at import, not at start. The warm path reads a compact cache and never parses JSON. No reflection-heavy frameworks, no dependency-injection container. Keep the app in a single dex file; on Android 4.x multiple dex files slow every start. Pages other than the first load when idle. The app list comes from a disk cache and is refreshed afterwards. |
| Drawing | One View per layer so Android caches each layer's drawing separately. Only dirty layers redraw. Movement, scaling, rotation and fading use View properties and need no redraw. A pure-colour background is the window background, not a drawn rectangle. Paths, paints and glyph positions are built once and reused; nothing is allocated while drawing. Shadows are pre-rendered. |
| Old-Android specifics | Clipping to rounded shapes is not hardware accelerated before Android 4.3. Rounded images are drawn with a bitmap shader instead; other rounded clips use an off-screen buffer and are flagged in the Studio as costly. |
| Data | Subscriptions follow what is visible. Between frames only the latest value per key is kept. Each key has a maximum rate. A changed value that formats to the same text ("87.2" and "87.4" both show "87") causes no redraw. The clock follows the system's minute tick instead of a timer. Everything pauses when the launcher is not visible. |
| Memory | Images are downscaled at import to what the device can show. Opaque images use a 16-bit format where banding is acceptable. The validator enforces a decoded-bitmap budget per theme. Layers of pages that are not shown are released under memory pressure. Icon caches are bounded. |
| Sleep and wake | Treat every wake as a possible restart: re-read time, re-bind providers, mark values stale, re-check installed apps. See [architecture 3.3](01-architecture.md#33-start-sleep-and-wake). |
| Background limits | The launcher is the foreground app, so modern Android's background restrictions do not apply to it. Providers are bound from the foreground, which is permitted. There are no periodic background jobs and no wake locks. |
| Offline | No feature of the core needs a network. |

### 2.3 Measuring

- A developer overlay shows frame time, redraws per layer and expression evaluations per frame.
- Start phases are logged with timestamps on every start and included in the diagnostic report.
- Engine micro-benchmarks run in CI with thresholds, so a slow layout change fails a pull request.
- Each release is measured on the head unit by a written protocol.

## 3. Security and permissions

### 3.1 Threats and controls

| Threat | Control |
|---|---|
| Malformed or hostile package: files escaping the package folder, extreme compression ratios, huge content | Container checks before parsing; hard limits on size, file count, node count, image dimensions; file types checked by content. |
| Hostile image or font aimed at flaws in the system's decoders. **This is a real risk on Android 4.x, which no longer receives security fixes.** | Images from imported themes are decoded in an isolated process without permissions and passed on as plain pixel data. Fonts get structural checks in the engine before they reach the platform. Fonts cannot be isolated the same way, so a residual risk remains; the import dialog says where a theme came from, and the gallery phase adds review and signatures. |
| A theme triggers things the user did not expect | Actions come from a fixed catalog. The classes a theme uses are disclosed at import. Vehicle commands need separate approval. No arbitrary intents, no network access, no file access from themes. |
| A theme imitates a system prompt to trick the user | System prompts are drawn by the launcher in a layer above all theme content, which themes cannot draw into or cover. |
| A theme hides warnings or traps the user | Reserved gesture, reachability check at import, launcher-drawn warning overlay and demo badge. |
| A faulty or hostile provider sends false data or floods the launcher | Providers are enabled one by one by the user. Every value is checked against the catalog's type and range. Updates are rate limited. Providers run in their own process and cannot draw. |
| Another app uses a provider to send vehicle commands | The provider SDK verifies its caller before accepting anything. |
| Someone on the same network abuses the live link | Off by default, parked only, pairing code shown on the head unit, session token, automatic switch-off, and no link message that triggers an action. |
| Private data leaves the device | No telemetry. A device snapshot contains the app list and screen data and is exported only on request; location and vehicle identity are never included. The diagnostic report is shown before it is shared. |
| Compromised dependency | Very few dependencies; pinned versions; signed releases. |

One point outside software control: an aftermarket launcher must never be the *only* place where safety-relevant vehicle information is shown. The instrument cluster stays authoritative. The documentation and the provider guide say so plainly.

### 3.2 Permissions by feature

"Special access" means the user must switch it on in Android's settings; an app cannot simply request it.

| Feature | Needs | Notes |
|---|---|---|
| Being the home app | User choice; system role dialog on Android 10+ | Some vendor firmware starts its own launcher regardless. |
| List and launch apps | Nothing up to Android 10; a manifest declaration for launcher entries on 11+ | |
| Wi-Fi, Bluetooth, mobile signal status | Network and Wi-Fi state; Bluetooth (runtime permission on Android 12+) | The Wi-Fi network name also needs location permission on Android 8.1+. |
| Switching Wi-Fi or Bluetooth | Works directly on old Android | Since Android 10 (Wi-Fi) and 13 (Bluetooth) apps may only open the system panel. Quick settings become shortcuts to panels there. |
| Media play, pause, next, previous | Nothing | Sent as media key events. |
| Media title, artist, cover, progress | Notification access (special access) on Android 5.0+ | Android 4.4: partly. Android 4.1–4.3: only what individual players announce by broadcast. |
| Notifications module | Notification access, Android 4.3+ | Not possible on 4.1–4.2. |
| Screen brightness | Modify system settings (special access on Android 6.0+) | Many head units control the backlight through vendor software instead. |
| Volume | Nothing for Android's own volume | Many head units route volume through their own amplifier controller, reachable only by an integration. |
| Location, GPS status, GPS speed | Fine location (runtime permission on Android 6.0+) | |
| Weather | Internet | On Android 4.x secure connections need a bundled configuration and certificate store, because the system's are outdated. |
| Import from USB or storage | Storage read permission up to Android 12; the system file picker (no permission) on 4.4+ | On 4.1–4.3 known folders are scanned directly. |
| Live link | Internet, Wi-Fi state | Local network only. |
| Hosting Android app widgets | The user confirms each widget in a system dialog | Planned later. |
| Showing warnings above other apps | Draw-over-other-apps (special access) | Not planned by default. |
| Embedding another app, for example a navigation map | Not available to ordinary apps on any Android version | See limitations. |

### 3.3 Needs manufacturer or integration support

These cannot be solved by the launcher alone, on any Android version:

- vehicle data of any kind: speed, fuel, doors, tyres, climate state, warnings;
- vehicle commands: climate, seat heating, mirrors;
- steering-wheel buttons, reverse-gear and camera triggers, ignition on and off events;
- built-in radio tuner control;
- amplifier volume and backlight on many units;
- suppressing vendor overlays such as the reference design's "factory A/C window";
- remaining the home app where the firmware insists on its own.

Each is a job for a provider written for that unit or car. On Android Automotive OS, where Google defines a vehicle interface, the home role is normally reserved for the manufacturer's own launcher; that platform is not a target of the first releases.

## 4. Technical limitations and potential problems

| # | Limitation or risk | Effect | Mitigation |
|---|---|---|---|
| 1 | **No standard for vehicle data on aftermarket units.** Every vendor and often every firmware differs; interfaces are undocumented. | Vehicle modules work only where someone has written a provider. | Provider SDK, a generic OBD-II provider that works with a cheap adapter on most cars, GPS speed as a universal fallback, honest "not on this car" states. |
| 2 | **Vendor firmware may not accept a replacement launcher**, or may restart its own on certain events. | The project could be unusable as home app on some units. | Checked first, on the target unit, in Phase 0. Per-unit notes in the documentation. |
| 3 | **Android 4.x gaps:** no media metadata API, no notification access, old TLS, no rounded-clip acceleration. | Some modules are reduced or unavailable on the oldest devices. | Capabilities with visible degradation; the Studio shows what the loaded device cannot do. |
| 4 | **Supporting API 16 forbids current Android libraries.** | More code written by hand; fewer ready-made parts; contributors used to modern Android must adapt. | Small, focused code base; the engine carries most logic and is platform-free. |
| 5 | **Browser and car will not match pixel for pixel.** Anti-aliasing, glyph rendering and panel colour differ. | "Matches" means identical geometry and near-identical pixels. | Shared engine, conformance fixtures, device screenshot comparison; tolerance defined in Phase 0. |
| 6 | **Kotlin Multiplatform for the web may disappoint** in bundle size, speed or interface ergonomics. | Engine work would double. | Phase 0 spike with budgets; fallback is two engines behind the same fixtures. |
| 7 | **A design-tool-grade editor is very large.** | The Studio can absorb unlimited time. | A fixed MVP scope table; features enter only with a decision. |
| 8 | **Free-form design and many screen shapes pull against each other.** | A theme needs design work per screen class. | Constraints, variants, side-by-side previews, coverage warnings. No promise of automatic adaptation. |
| 9 | **No code in themes** means some ideas cannot be built by theme authors. | Requests for new primitives land on the core team. | A clear process for proposing primitives; capability flags; the list stays short on purpose. |
| 10 | **Embedding other apps is impossible** for an ordinary app. | No live third-party navigation map inside the dashboard. | Shortcuts to navigation apps; later an app-widget host (some navigation apps offer widgets) and an own map view on Android 5+. |
| 11 | **Navigation data** (next turn, arrival time) is not offered by most navigation apps. | These modules depend on specific apps or notification parsing. | Treated as provider work, app by app; not promised. |
| 12 | **Blur and soft shadows are expensive on old GPUs.** | No glass effects on old devices; shadows are static. | Pre-rendering; optional capability on new Android with mandatory fallback. |
| 13 | **Complex scripts and right-to-left text** fall back to platform text layout. | Weaker match between Studio and car for those languages. | Documented; improved later from the same font-table approach. |
| 14 | **Suspend and resume** behaviour is vendor-specific. | Stale data or missing apps after wake if handled naively. | Wake routine that distrusts all cached state. |
| 15 | **Font and artwork licences** in community themes. | Legal exposure for a gallery. | Licence files required in packages; review checklist. |
| 16 | **Driver distraction and local law.** A fully free theme format allows unsafe designs: tiny text, video-like animation, editing while moving. | Responsibility cannot be delegated entirely to theme authors. | Studio warnings, parked-only editing, reduce-motion, limits on animation rates, and a documented position on what the launcher will not do. |
| 17 | **The Studio served from the head unit runs without the browser's secure-context features.** | No file-system access API, no service worker in that mode. | Core functions are built without them. |
| 18 | **Scope.** Four products, one maintainer at the start. | The largest risk of all. | The MVP proves the architecture with the smallest useful slice; later phases are independent and can be picked up by contributors. |

## 5. Testing strategy

### 5.1 Layers

| Layer | What is tested | How | Runs |
|---|---|---|---|
| Engine units | Expressions, layout, text layout, token resolution, validation rules | Shared tests compiled for JVM **and** JS, so a platform difference inside the engine fails a test | Every pull request |
| Conformance, strict | For each fixture (theme + viewport + data): the display list | Compared byte for byte with the stored expectation, on both targets | Every pull request |
| Conformance, visual | For each fixture: the image from each painter | Android painter on emulators (API 16 and current) and in a fast JVM-based screenshot run where it is faithful enough; Canvas 2D painter in headless Chromium, Firefox and WebKit. Each compared with its golden image and with the other painter within the tolerance | Pull request (fast subset), nightly (full matrix) |
| Robustness | Package reader, JSON reader, expression parser, font and SVG readers | Generated and mutated inputs: never crash, always finish, bounded memory. A corpus of hostile packages (path escapes, compression bombs, oversized images, broken fonts) | Nightly |
| Migration | Every archived theme of every past format version | Migrates, validates, and renders to the same golden images | Every pull request touching the engine |
| Launcher behaviour | Activation state machine with injected faults; provider death and reconnection; profile survival across process kill; app install and removal; wake routine; action classes | Instrumented tests on emulators | Pull request (current Android), nightly (API 16) |
| Performance | Engine layout and evaluation time; allocation counts | Micro-benchmarks with thresholds | Every pull request |
| Device protocol | Start time, frame times, ignition cycles, USB import, 24-hour run on demo data watching memory, touch accuracy, readability by day and night | Written checklist on the head unit | Every release |
| Studio core | Every command has an exact inverse; snapping maths; import-export round trip | Unit and property-based tests | Every pull request |
| Studio end to end | The acceptance workflow, steps 3 to 10; panel behaviour | Playwright | Every pull request |
| Full round trip | Package from the Studio test → install and import on an emulator → screenshot → comparison with the Studio rendering | Scripted across both toolchains | Nightly |
| Security | Disclosure and enforcement of action classes; provider caller verification; link pairing | Targeted tests | With the feature, then nightly |

### 5.2 Devices and screens

| Target | Purpose |
|---|---|
| The head unit (Android 4.2.2, 1920 × 720) | Reference for behaviour and performance |
| Emulator API 16 | Oldest supported runtime |
| Emulator API 21 | First version with media sessions and platform letter spacing; checks that both code paths agree |
| Emulator, current API | Permissions, roles, package visibility, background rules |
| Emulator screen configurations 1024 × 600, 1280 × 720, 1280 × 800, 1920 × 720, 1920 × 1080, 1920 × 1200 and one portrait size | Screen classes and scaling |
| One current physical Android device | Real GPU and touch |

### 5.3 Rules for changes

- A new format feature arrives with fixtures, both painters, validation rules, documentation and, if it changes meaning, a migration.
- A bug in rendering is first reproduced as a fixture, then fixed.
- Golden images change only in a pull request that says why.
