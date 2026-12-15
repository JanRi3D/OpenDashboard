# 01 — Architecture

Status: **agreed on 15 December 2026.** Decisions D1–D14 are recorded in the [decision records](../adr/README.md); the project owner's answers to the questions are in the [README](README.md#questions-and-answers). D3 and D9 still have to pass their Phase 0 spikes.

Terms used throughout the blueprint:

| Term | Meaning |
|---|---|
| **Theme** | A package (`.odtheme`) that describes a complete interface: design tokens, pages, navigation, components and assets. Data only, no code. |
| **Page** | One full-screen layout, for example Home, Apps or Climate. |
| **Shell** | The parts of the screen that stay while pages change, for example the bottom navigation. Designed with the same tools as a page. |
| **Node** | One element of a layout (a text, a shape, a container…). A **primitive** is a node type built into the engine. |
| **Component** | A reusable group of nodes with parameters. |
| **Module** | A component published with a name, description, size rules and parameters so it appears in the module library. Every module is a component. |
| **Slot** | A named place in a page that holds one module and can be refilled on the head unit without the Studio. |
| **Data key** | The name of a live value, for example `vehicle.speed`. |
| **Provider** | A source of data keys and executor of commands. Built into the launcher or shipped as a separate APK. |
| **Binding** | A connection from a node property to an expression over data keys. |
| **Action** | What happens when the user interacts with a node. |
| **Profile** | One person's configuration: app assignments, units, chosen options and their edits on top of a theme. |
| **Engine** | The shared library that turns a theme plus data into a display list. |
| **Display list** | A flat list of drawing operations with final pixel geometry: "fill this rounded rectangle here, draw these glyphs there". |
| **Painter** | The small platform-specific piece that draws a display list: one for Android, one for the browser. |

---

## 1. Technology evaluation

### 1.1 The constraint that decides most of it

The project skeleton in this repository sets `minSdk = 16`, and my notes record the first target device as an ADAYO head unit running Android 4.2.2 (API 17) at 1920 × 720. The reference design is drawn at exactly that size. I treat "must run on Android 4.2" as a hardware fact, not as a decision. The project owner confirmed it (question Q1). It removes half of the candidate technologies before any comparison starts:

| Technology | Lowest Android it supports | Usable on API 16/17? |
|---|---|---|
| Jetpack Compose | API 21 at its launch; AndroidX's default minimum for new releases is now API 23 | No |
| Flutter | API 21 or higher | No |
| System WebView | Pre-Chromium WebKit before Android 4.4; not updatable on most head units even on newer versions | Technically present, practically unusable |
| Current AndroidX libraries | API 23 for new releases; older releases can be pinned but get no fixes | Only frozen old versions |
| Kotlin language and standard library | No API floor | Yes |
| `android.view` + `android.graphics.Canvas`, hardware accelerated | API 11+ | Yes |
| `Choreographer` frame clock | API 16 | Yes |

Old Android also lacks platform features a dashboard wants. These gaps do not disappear with a different UI toolkit, so the engine must work around them itself:

| Missing on API 16/17 | Arrived in | Consequence |
|---|---|---|
| `Paint` letter spacing and OpenType features (tabular digits) | API 21 | The engine positions glyphs itself (see D9). |
| Variable fonts | API 26 | Themes ship one static font file per weight. |
| Vector drawables | API 21 | The engine parses and draws SVG path data itself. |
| Reading other apps' media metadata (`MediaSession`) | API 21 (partly 19) | Media title/artist is best-effort on old devices; controls still work. |
| Notification access | API 18 | No notification module on API 16/17. |
| TLS 1.2 by default; modern root certificates | API 20; Android 7.1.1 | Network features (weather, downloads) need a bundled TLS configuration and trust store. |
| Blur as a GPU effect | API 31 | Shadows are pre-rendered; background blur is not offered on old devices. |
| `java.time` | API 26 | Date and time formatting lives in the engine. |

A build check of the untouched skeleton against the current toolchain is recorded in [04-engineering.md](04-engineering.md#11-toolchain-check).

### 1.2 Android renderer

The launcher's interface is not written by us in code. It is *data* that arrives in a theme. So the real question is not "which UI toolkit do we like" but "what turns an arbitrary tree of themed nodes into pixels fastest and most predictably".

| Option | Performance on weak hardware | Hardware reach | Match with browser preview | Flexibility for themes | Maintenance and contributors | Verdict |
|---|---|---|---|---|---|---|
| **A. Own retained scene renderer on `android.graphics.Canvas`, hosted in plain Views** | Best. No toolkit between theme and GPU; invalidation is under our control. | API 16 to current, any GPU that runs Android's own UI. | High. Canvas and the browser's Canvas 2D have nearly the same drawing model. | Whatever primitives we define. | We own every line, which is work, but the code is small and has no moving dependencies. | **Recommended** |
| B. Jetpack Compose, building composables from the theme at runtime | Acceptable on modern devices, heavier cold start; a runtime-built tree loses most compiler optimisations. | API 23+. | Medium. Layout and text follow Compose's rules, which the browser would have to imitate. | High. | Best tooling and largest Android talent pool. | Rejected: API floor; adds a second declarative layer under a format that is already declarative. |
| C. Classic View widgets (`TextView`, `ImageView`, layouts) inflated from the theme | Poor for deep trees; every node is a heavy object. | Everything. | Low. Widget measurement has many version-specific quirks. | Limited by widgets. | Simple to start, painful to finish. | Rejected |
| D. Flutter | Good on capable GPUs; high memory baseline and slow engine start for a home screen. | API 21+; risky on old Mali/PowerVR drivers. | Very high if the Studio is also Flutter (same renderer on the web). | High. | One codebase, but vehicle integrations must cross a platform channel, and Android-specific launcher work is awkward. | Rejected: API floor and GPU risk. The strongest alternative if old hardware were dropped. |
| E. WebView rendering the same web code as the Studio | Poor on old units: slow start, high RAM, input latency. | Useless before Android 4.4; engine version varies wildly after. | Perfect in theory, unpredictable in practice because the web engine differs per device. | Very high. | One codebase. | Rejected |
| F. Bundled Skia via the NDK, same Skia in the browser (CanvasKit) | Very good. | API 16+ with OpenGL ES 2. | Highest possible. | High. | Native build chain, several megabytes per CPU type, own text shaping stack, high barrier for contributors. | Not now. Kept possible: option A's painter can be replaced by a Skia painter later without touching themes. |

Option A is also what the API floor forces, but I would recommend it even without the floor. A theme engine needs exact control over layout, text and invalidation, and a general-purpose toolkit fights that control.

**D1 (agreed):** Support Android from API 16. Features that old Android cannot offer are declared as capabilities and degrade visibly, they are not faked.

**D2 (agreed):** The launcher draws themes with its own retained scene renderer on `android.graphics.Canvas`, hosted in plain Android Views. No Compose, Flutter or WebView in the launcher.

### 1.3 Studio canvas

| Option | Match with the launcher | Editing comfort | Performance | Verdict |
|---|---|---|---|---|
| **Custom painter on Canvas 2D, fed by the engine's display list** | High: the same display list is drawn through an API that maps almost one-to-one to Android's Canvas. | We build selection, handles and snapping ourselves as a separate overlay. | Good for thousands of operations. | **Recommended** |
| SVG or DOM elements per node | Low: the browser's layout and text engine decides the result. | Easiest: free hit-testing and CSS. | Degrades with many nodes. | Rejected for the preview; fine for the editing overlay. |
| Konva.js | Low to medium: brings its own scene graph and text layout, so we would keep two models in sync. | Good built-in transformer. | Good. | Rejected |
| Fabric.js | Low: object model made for image editors, own serialisation. | Good. | Medium. | Rejected |
| CanvasKit (Skia compiled to WebAssembly) | Highest. | Same as Canvas 2D. | Very good; adds about 3 MB of download. | Plan B if Canvas 2D text or anti-aliasing deviates too much in the Phase 0 measurement. |

Konva and Fabric are good libraries for apps whose document *is* the library's object model. Here the document is the theme and the renderer must behave like Android, so a library with its own opinions about text and transforms works against the main requirement.

For the surrounding application (panels, trees, forms) I compared React, Vue and Svelte. The difficult part of the Studio is the document engine and canvas, and that part is framework-free TypeScript in any case. For the shell I recommend **React with TypeScript**: not because it is popular in general, but because for a volunteer project the size of the contributor pool matters, and because the editor-grade building blocks we need (accessible menus and popovers, tree views with drag and drop, colour pickers) are most mature there. Svelte would give a smaller bundle and less boilerplate; Vue has no decisive advantage or disadvantage. To keep this choice cheap to revisit, the shell is a thin layer over `studio-core`, which has no framework dependency.

**D4 (agreed):** Studio = TypeScript, a framework-free `studio-core`, a React shell, a custom Canvas 2D painter. A static web app with local storage. No server in the first releases.

### 1.4 Shared rendering logic or two implementations of one specification?

This is the most important architectural choice, so here are the three honest options.

**Share the pixels** (Flutter both sides, WebView both sides, Compose Multiplatform both sides). Gives the best match with the least thinking. Ruled out by the hardware floor and by the weak web engines on head units.

**Share nothing but a written specification.** A Kotlin renderer and a TypeScript renderer each implement the spec, and a test suite keeps them honest. Each side is idiomatic and independent. The cost: every feature is built twice, and in a volunteer project the two sides will not move at the same speed. Each difference in rounding, text fitting or expression semantics becomes a bug report of the form "it looked different in the Studio", which is exactly the promise the project is built on.

**Share the logic, not the pixels.** Everything that *decides* what the screen looks like is written once: parsing, validation, migration, token resolution, component expansion, expressions, conditions, layout, text layout, animation timing and hit testing. This engine outputs a display list. Each platform contributes only a painter that draws the list, plus input and data plumbing. The places where implementations typically drift apart are shared; only rasterisation (anti-aliasing, glyph rendering) still differs.

I recommend the third option, with the engine written in **Kotlin Multiplatform** compiled for the JVM (Android) and for JavaScript (Studio):

- Android contributors work in the language they already use.
- The Studio consumes the engine as an npm package with TypeScript typings and treats it as a black box with a coarse interface: theme files and data in, diagnostics and display list out.
- Engine tests run on both targets from the same source, which catches platform differences inside the engine early.
- The data simulator is part of the engine, so the Studio's simulated vehicle data and the launcher's demo mode replay the same scenarios.

Risks of this choice, stated plainly:

| Risk | How it is contained |
|---|---|
| The Kotlin-to-JavaScript export interface is limited and its TypeScript typings are still marked experimental. | Keep the boundary coarse (JSON text and typed arrays), hand-write a thin typed wrapper. |
| JavaScript bundle size and performance while dragging on the canvas. | Measured in Phase 0 against explicit budgets. |
| Kotlin Multiplatform libraries on Android 4.x (for example the JSON library) are not tested upstream on such old runtimes. | Phase 0 runs the engine on an API 16 emulator and the real head unit; fallback is a small JSON reader inside the engine. |
| Fewer web developers can change the engine. | Accepted. The engine changes rarely compared with the Studio's interface. |

Kotlin/Wasm and Compose for Web are still beta; neither is needed. The JavaScript target is stable.

**If the Phase 0 spike fails its budgets**, the fallback is option two: a Kotlin engine and a TypeScript engine behind the same conformance fixtures. The fixtures and golden images are built in either case, so the fallback costs duplicated engine work, not a redesign.

**D3 (agreed, pending the Phase 0 spike):** One shared engine in Kotlin Multiplatform (JVM + JS) that outputs a display list; two thin painters. Confirmed or replaced after the Phase 0 spike.

### 1.5 Existing formats and tools considered

| Candidate | Why it is relevant | Why not adopted |
|---|---|---|
| Rive | Interactive graphics with state machines and data binding, runtimes for Android and web. | The editor is a proprietary hosted product, the format is binary and tied to it, the Android runtime needs API 21+ and its own GPU renderer. Community themes would depend on one company's tool. |
| DivKit and similar server-driven UI frameworks | JSON layouts with variables, expressions and actions on Android and web. The closest prior art for the data model. | API 21+, card-oriented layout, and the web client renders with DOM, so there is no drawing-level match. Its split of variables, expressions and actions is a model worth learning from. |
| Lottie | Proven declarative animation. | Animation playback only; no layout, data or interaction. Could become an optional node type later. |
| QML / Qt | A mature declarative UI language used in real car dashboards. | QML embeds JavaScript, which breaks the "no executable code in themes" rule; large runtime; licensing; no API 16. |
| Formula-driven widget makers on Android (Kustom family) and existing car launchers with skins | Prove that designer-made, formula-driven interfaces run well on weak devices and that there is demand. | Closed formats, on-device editors only. To my knowledge none offers an open declarative format with a browser editor; I have not surveyed this exhaustively. |

### 1.6 Recommended stack

| Part | Choice |
|---|---|
| Engine | Kotlin Multiplatform, targets JVM and JS, no UI dependencies |
| Launcher | Kotlin, plain `android.view` and `android.graphics`, no AndroidX beyond what a build strictly needs, coroutines for concurrency |
| Launcher storage | JSON files with atomic replace, a synchronous flag file for crash detection; no database |
| Provider interface | Android bound services with AIDL, published as a small SDK |
| Studio | TypeScript, React shell, framework-free `studio-core`, Canvas 2D painter, IndexedDB, zip handling in the browser |
| Theme package | ZIP container with JSON documents and assets, JSON Schema published with the spec |
| Build | Gradle for engine and launcher, pnpm workspace for the Studio, one repository |
| CI | GitHub Actions: engine tests on JVM and JS, golden-image comparison between both painters, emulator runs on the oldest and a current Android |

---

## 2. Overall architecture

### 2.1 Principles

1. **The theme is the interface.** The launcher core contains no layout of its own for themeable screens. The default theme is an ordinary theme package built by the same tooling and shipped inside the APK.
2. **Data only.** Themes contain documents and approved asset types. The only "logic" is a small expression language that cannot loop, store or call out.
3. **One engine decides, two painters draw.**
4. **Themes do not know where data comes from.** They name data keys. Providers supply them. The launcher has no vehicle-specific code.
5. **Absent is a value.** Every data key always has a status. "Not supported on this car" is shown as such and is never replaced by invented numbers outside a clearly marked demo mode.
6. **The user can always get out.** A reserved gesture, a fixed system menu and a last-resort screen that does not use the theme engine survive any theme.
7. **The theme is immutable; personal changes are an overlay.** This makes updates, reset and sharing simple.

### 2.2 Diagram

```mermaid
flowchart TB
  subgraph SPEC["Specification — source of truth"]
    S1["Theme format and JSON Schema"]
    S2["Data key and action catalog"]
    S3["Conformance fixtures and golden images"]
  end

  subgraph ENGINE["Shared engine — Kotlin Multiplatform (JVM + JS)"]
    E1["Parse, validate, migrate"]
    E2["Resolve tokens, components, screen variants"]
    E3["Expressions, conditions, UI state"]
    E4["Layout and text layout"]
    E5["Display list, hit testing, animation timing"]
    E6["Data simulator"]
    E1 --> E2 --> E3 --> E4 --> E5
  end

  subgraph STUDIO["OpenDashboard Studio — browser"]
    W1["React shell: library, layers, properties, toolbar"]
    W2["studio-core: document, commands, undo, snapping"]
    W3["Canvas 2D painter and editing overlay"]
    W4["Local projects in IndexedDB"]
    W1 --> W2 --> W3
    W2 --> W4
  end

  subgraph LAUNCHER["OpenDashboard launcher — Android"]
    L1["Theme manager: import, compile, activate, fall back"]
    L2["Scene runtime: layers, animation driver, input"]
    L3["Android Canvas painter"]
    L4["Data hub"]
    L5["Action dispatcher"]
    L6["Profile store and app catalog"]
    L7["System screens and safe mode"]
    L1 --> L2 --> L3
    L4 --> L2
    L2 --> L5
    L6 --> L2
  end

  subgraph PROVIDERS["Providers"]
    P1["Built in: time, system, apps, media, location, weather, demo"]
    P2["Separate APKs over AIDL: vehicle, OBD, radio and others"]
  end

  PKG[(".odtheme package")]
  SNAP[("Device snapshot")]

  SPEC --> ENGINE
  ENGINE -->|"npm package"| STUDIO
  ENGINE -->|"Gradle module"| LAUNCHER
  STUDIO -->|"export"| PKG
  PKG -->|"import, later live link"| L1
  LAUNCHER -->|"export"| SNAP
  SNAP -->|"import"| STUDIO
  P1 --> L4
  P2 --> L4
  L5 --> P1
  L5 --> P2
```

### 2.3 What each part owns

| Part | Owns | Must not contain |
|---|---|---|
| Specification | Theme format, schema, catalogs, fixtures | Implementation details |
| Engine | Every decision about what is drawn where, and the meaning of expressions | Android or browser APIs, I/O, threads |
| Android painter | Drawing a display list with `android.graphics`, bitmap and typeface caches | Layout or theme knowledge |
| Scene runtime | Hosting layers, running the frame loop, forwarding touches to the engine's hit test | Knowledge of specific modules |
| Theme manager | Package safety checks, compile cache, activation and fallback | Rendering |
| Data hub | Routing keys to providers, subscriptions, rate limiting, staleness | Vehicle-specific code |
| Action dispatcher | Executing catalog actions, permission classes, driving restrictions | Arbitrary intents from themes |
| Providers | Talking to one data source | Knowledge of themes |
| Studio | Editing, preview, simulated data, import and export | Its own interpretation of the format |

---

## 3. Launcher architecture

### 3.1 Processes and entry points

| Component | Role |
|---|---|
| `HomeActivity` | Registered for the `HOME` category, single instance. Hosts the scene runtime. |
| `SystemActivity` | Settings, theme manager, slot editor, app and action pickers. Fixed structure, rendered by the engine from documents built into the APK, coloured by the active theme's tokens. |
| `RescueActivity` | Last resort. Plain Android widgets, no engine: open an app list, open Android settings, restore the default theme, export a diagnostic report. Also exposed as a second launcher icon so it can be reached from any other launcher. |
| `ImportActivity` | Receives `.odtheme` files from file managers and USB storage. |
| `HubService` | A bound service inside the launcher process that owns the data hub and provider connections, so they survive activity recreation. Not a foreground service; the launcher is the foreground app. |
| Asset decoder (isolated process) | Decodes untrusted images from imported themes in a process without permissions, then hands back clean bitmaps. See [security](04-engineering.md#3-security-and-permissions). |

### 3.2 Scene runtime: from theme to frames

1. At import time the theme is validated, migrated and **compiled**: tokens resolved, components expanded, expressions parsed, paths converted, images downscaled to the device. The result is cached on disk, keyed by theme hash, engine version and screen configuration.
2. At start the launcher loads the compiled scene, asks the engine for the layout at the real screen size and receives a display list **split into layers**.
3. Each layer is one lightweight `View` whose `onDraw` replays its slice of the display list. Layers are created automatically: one for static background content, one per module instance, one per animated group.
4. When data changes, the engine re-evaluates only the expressions that depend on the changed keys. If a resolved property really changed, only the affected layer is invalidated. Android re-records only that layer's drawing.
5. Animations of position, scale, rotation and opacity are applied as View properties on the layer. They do not re-record any drawing, so they stay smooth on weak hardware.
6. All updates are collected and applied once per frame on the `Choreographer` callback.

```mermaid
sequenceDiagram
  participant P as Provider
  participant H as Data hub
  participant E as Engine
  participant R as Scene runtime
  participant V as Layer views
  P->>H: update(vehicle.speed = 87, ok)
  H->>H: conflate, rate limit, stamp time
  H->>R: changed keys (next frame)
  R->>E: apply(changes)
  E->>E: re-evaluate dependent expressions only
  E-->>R: dirty layers + new display list slices
  R->>V: invalidate dirty layers
  V->>V: replay slice on Canvas
```

### 3.3 Start, sleep and wake

Start order, with the goal that something correct is on screen as early as possible:

1. Read the crash flag (one small synchronous file).
2. Choose the theme to load: active, last known good, built-in default or rescue (see 3.4).
3. Load the compiled scene and draw the first frame. Values that are not yet known show their "loading" presentation, which by default is the same as "unavailable": a dash.
4. Connect the data hub and subscribe to the keys of the visible page.
5. Load the app catalog from its disk cache, then refresh it in the background.
6. When idle, prepare the other pages.

Head units rarely do a clean shutdown. Many suspend with the ignition and resume later, sometimes after days, sometimes with the process killed. On every wake the launcher therefore treats its state as suspect: it re-reads the clock immediately, re-binds providers, marks all values stale until fresh ones arrive, and compares the installed-app list with its cache because package broadcasts are often lost during suspend. Nothing depends on `BOOT_COMPLETED` alone.

### 3.4 Activation and fallback

A new theme is activated like a transaction, and the previous one is kept.

```mermaid
stateDiagram-v2
  [*] --> Staged: import file
  Staged --> Rejected: package or schema check fails
  Staged --> Compiled: validate, migrate, compile
  Compiled --> Rejected: device cannot run required features
  Compiled --> Trial: render every page off screen
  Trial --> Rejected: error or over budget
  Trial --> Active: user confirms
  Active --> LastKnownGood: next theme activated
  Active --> Fallback: crash loop detected
  Fallback --> LastKnownGood: previous theme still valid
  Fallback --> BuiltInDefault: otherwise
  BuiltInDefault --> Rescue: engine itself fails
```

- **Crash-loop detection:** a counter is written synchronously before the theme loads and cleared after the launcher has run stably for a short time. Two failed starts in a row trigger the fallback.
- **Per-module containment:** if evaluating or drawing one module fails, that module is replaced by a neutral placeholder and the rest of the page stays up.
- **Reserved gesture:** a long press with three fingers anywhere (exact gesture to be tested on real touch panels) opens the system menu regardless of what the theme draws. Themes cannot intercept it.
- **Reachability check:** a theme is only accepted if, from its start page, the user can reach the app list and the system settings through its own controls. The reserved gesture is the backstop, not the primary route.
- **Restore default:** always available in the system menu and in the rescue screen. It switches to the built-in theme; the user's themes stay installed.

### 3.5 System screens

**D7 (agreed):** Settings, theme manager, slot editor, pickers, permission prompts and the warning overlay have a fixed structure owned by the launcher. They take colours, fonts, radii and motion from the active theme's tokens, so they look like part of the theme, but a theme cannot rearrange or remove them.

The app list is the one borderline case. Designers will want to restyle it, so a theme may define its own Apps page from the same primitives (the reference design does). The launcher keeps a built-in app list as well, reachable from the system menu and the rescue screen.

### 3.6 Editing on the head unit

The reference design's "Edit Home" screen works with five named places and a list of modules. That is the right amount of editing for a car: choose what sits in each slot, assign apps to shortcuts, pick a palette, accent and units. Free-form design happens in the Studio.

On-device editing is refused while the vehicle is moving when a provider reports speed or gear. Without such data the launcher asks for confirmation that the car is parked and uses GPS speed as an additional signal when available.

### 3.7 Launcher features and where they live

| Feature from the brief | Realised as |
|---|---|
| Default home app, automatic start | `HOME` intent filter; the system starts the launcher. On Android 10+ the role is requested through the system dialog. |
| App discovery, search, favourites | App catalog (package manager scan with disk cache) exposed as list data keys `apps.all`, `apps.favorites`, `apps.search`. |
| Custom shortcuts and icons | Stored in the profile: a shortcut is an action plus label plus icon. Icons come from the theme's icon set, the app itself or a user image. |
| Configurable navigation bar | Part of the theme's shell; its app places are slots filled from the profile. |
| Multiple dashboard pages | Pages in the theme; navigation by actions and optional swipe between pages listed in a pager. |
| Offline operation | Nothing in the launcher requires a network. Weather and downloads are optional providers. |
| Persistent settings, several profiles | Profile store; one directory per profile, atomic writes, automatic backup copy. |
| Fast start and recovery after sleep | Compiled scene cache, staged start, wake routine (3.3). |

---

## 4. Module and plugin architecture

"Everything is a module" is achieved by keeping the core free of module-specific interface code. The core knows primitives, data keys and actions. A clock, a speedometer or a media card is a *document* that combines them.

### 4.1 Three levels of extension

| Level | What a third party ships | Code runs where | Can be previewed in the Studio | Planned for |
|---|---|---|---|---|
| **1. Declarative module** | A component document plus assets, alone (`.odmodule`) or inside a theme | Nowhere, it is data | Yes, exactly | First release |
| **2. Provider** | An APK that offers data keys and commands | In its own process, with its own permissions | Through simulated values for its keys | After the MVP (Phase 6) |
| **3. Code-rendered module** | An APK that draws its own content into a region | In its own process; shown through Android's app-widget mechanism, or an embedded surface on Android 11+ | Placeholder only | Later, if demand justifies it |

Most requests for "a new module" turn out to be either a new arrangement of existing primitives (level 1) or a new source of data (level 2). A new *primitive*, such as a map view, needs a launcher release and is announced as a capability that themes can require.

**D6 (agreed):** Modules are declarative components. Data and commands come from providers. No third-party code is loaded into the launcher process, now or later.

I recommend against a scripting sandbox for modules (JavaScript, Lua or WebAssembly inside the launcher). It would cost start-up time and memory on weak hardware, open a security surface on devices that never receive patches, and break the guarantee that the Studio preview behaves like the car.

### 4.2 Anatomy of a module

A module declares:

- identity, version, category, description and preview image;
- **parameters** with types, labels and defaults, which become the fields in the Studio's properties panel (text, number, colour, choice, icon, data binding, condition, action);
- **size rules**: minimum, default and whether it may be resized horizontally, vertically or both;
- the data keys it needs and which are optional;
- its node tree, which reads parameters as `props.name`.

A complete example is in [02-theme-format.md](02-theme-format.md#82-example-module-definition).

The built-in module library (clock, date, reading, shortcut, shortcut grid, status line, now playing, media controls, warning pill and so on) is delivered as such documents, not as Kotlin classes.

### 4.3 Anatomy of a provider

A provider is an Android service that the launcher discovers by intent filter and binds to. The interface, published as a small SDK:

```
getInfo()                         -> id, name, version, interface version
getCapabilities()                 -> list of key specs: key, type, unit, range, read or command
subscribe(keys, options, callback)
unsubscribe(keys)
invoke(command, arguments)        -> result
callback.onUpdate(batch)          -> list of (key, status, value, timestamp)
```

- Providers are **never trusted**: every value is checked against the type and range the catalog defines for its key. Out-of-range values become `error`, not pixels.
- A provider does nothing until the user enables it. The enable dialog lists the keys it offers and, separately and prominently, any commands that change something in the vehicle.
- If several providers offer the same key (speed from the vehicle bus, from an OBD adapter and from GPS), the user sets the order of preference. The hub switches to the next source when one becomes unavailable.
- If a provider process dies, its keys become `unavailable` and the hub reconnects with increasing delays.
- Providers must check that their caller is an approved OpenDashboard build, otherwise any app on the device could send vehicle commands through them. The SDK includes this check.
- Keys outside the standard catalog use the provider's own namespace: `ext.<provider>.<name>`. The reference design's "any of the 390 signals" tile binds to such keys.

Built-in providers use the same internal interface, without the process boundary.

---

## 5. Data binding and actions

### 5.1 Data keys

Keys are dotted lower-case names. The catalog, a file in the specification, defines for each key its type, canonical unit, valid range, meaning and update class. The brief's examples map onto it like this:

| Key | Type | Notes |
|---|---|---|
| `system.time` | instant | `system.date` is an alias with a date default format |
| `system.bluetooth.connected` | boolean | |
| `system.wifi.level` | fraction 0–1 | |
| `media.title`, `media.artist` | text | |
| `media.albumArt` | image | |
| `media.progress` | fraction 0–1 | plus `media.position`, `media.duration`, `media.state` |
| `vehicle.speed` | speed | canonical unit metres per second; shown in the user's unit |
| `vehicle.rpm` | rotational speed | |
| `vehicle.fuel.level` | fraction 0–1 | the brief's `vehicle.fuel` |
| `vehicle.range` | distance | |
| `vehicle.temperature.outside` | temperature | |
| `vehicle.warnings` | list of warning items | each with severity and text |
| `weather.temperature` | temperature | |
| `apps.all`, `apps.favorites` | list of app items | |
| `nav.page` | text | the id of the page currently shown |

**D11 (agreed):** Themes use these short keys. For every vehicle key the catalog names the matching signal in COVESA's Vehicle Signal Specification, the open industry vocabulary, so that integration authors have an exact definition of units and meaning. Themes never see VSS paths.

### 5.2 Every value has a status

A key never resolves to a bare value. It resolves to:

| Field | Content |
|---|---|
| `status` | `ok`, `loading`, `stale`, `unavailable` (source exists but has no value now), `unsupported` (no provider offers this key), `denied` (permission missing), `error` |
| `value` | present when status is `ok` or `stale` |
| `timestamp` | when the provider produced it |
| `source` | provider id, and a flag when the source is simulated |

How the interface reacts:

| Situation | Default behaviour | What a theme can do |
|---|---|---|
| Missing value in a text | The text shows a dash in the secondary colour. | Set a `fallback` text, or hide the node with `visibleWhen: "available(vehicle.speed)"`. |
| Unsupported feature | Same dash. In the slot editor the module is listed as "Not on this car", as in the reference. | Provide an alternative layout through conditions. |
| Permission missing | Dash plus a one-time prompt in the system menu explaining what to grant. | Nothing; permission prompts are the launcher's job. |
| Connection lost | After the key's stale time the status becomes `stale` and the value is shown dimmed; after its timeout it becomes `unavailable`. | Style the `stale` state. |
| Simulated source active | A fixed "DEMO" badge drawn by the launcher above the theme. | Nothing; themes cannot hide it. |

### 5.3 Subscriptions and refresh rates

- The engine reports which keys the *visible* nodes depend on. Only those are subscribed. Leaving a page releases its keys.
- Each key has an update class in the catalog with a maximum rate, for example clock once per minute or second as needed, speed up to 10 per second, fuel once per second, tyre pressure every few seconds. Themes can ask for less, never for more.
- The hub keeps only the latest value per key between frames. A burst of 100 updates costs one evaluation.
- When the screen is off or another app is in front, all subscriptions pause, except those the warning overlay needs.

### 5.4 Expressions

Bindings and conditions use one small expression language, evaluated by the engine and therefore identical in the Studio and the car.

- Values: numbers, text, booleans, data keys, component parameters (`props.x`), theme UI state (`state.x`), interaction flags (`pressed`, `disabled`).
- Operators: arithmetic, comparison, `&&`, `||`, `!`, the conditional `a ? b : c`, and `a ?? b` meaning "b if a has no value".
- A fixed function library: `format`, `round`, `floor`, `ceil`, `clamp`, `min`, `max`, `mapRange`, `upper`, `lower`, `available`, `status`, `unit`, `count`, `first`.
- Fields of list items are read with a dot: `first(vehicle.warnings).text`.
- No loops, no assignments, no user-defined functions, no access to anything but the values above. Evaluation time is bounded by the length of the expression, and expression length and nesting are capped by validation.

Text uses templates: `"{{ format(vehicle.speed, 'speed') }}"` shows speed in the user's unit; `"{{ unit(vehicle.speed) }}"` shows "km/h" or "mph".

**Theme UI state** covers what the reference design does with small scripts: which tab is selected, whether the seat panel is open. A theme declares named state variables with a type and default; actions change them; conditions read them. State is not persisted unless marked so.

### 5.5 Actions

Any node can react to tap and long press. An action is an entry from a fixed catalog with parameters:

| Action | Class | Example |
|---|---|---|
| `nav.open`, `nav.back`, `nav.home` | navigation | open the Vehicle page |
| `state.set`, `state.toggle` | navigation | open the seat panel |
| `app.launch` | launch | start the app assigned to a slot, a role such as "navigation", or a named package |
| `apps.openDrawer` | launch | |
| `media.playPause`, `media.next`, `media.previous`, `media.seek` | media | |
| `theme.setOption`, `theme.switch` | appearance | choose the Mint accent |
| `system.open` | system | open Wi-Fi settings, Android settings, the launcher's system menu |
| `edit.open` | system | enter the slot editor (parked only) |
| `command` | control | `vehicle.climate.temperature.set` with a value; routed to the provider that offers it |

- A theme's manifest lists the action classes it uses. The import dialog shows them in plain words ("can start apps, control media playback, change climate settings").
- Themes cannot send arbitrary Android intents. "Execute an approved system action" means an entry of this catalog. A user can create their own shortcut with a custom intent on the device, because then the user is the author.
- `control` actions need the user's one-time approval per theme and per provider, and may be limited by the provider while driving.
- A failed action gives short, neutral feedback drawn by the launcher. A missing app opens the app picker for that slot instead of doing nothing.

---

## 6. Communication between Studio and launcher

**D12 (agreed):** Files first, live link later. The live link is designed now so the file path does not block it.

### 6.1 First release: files

| Direction | What | How |
|---|---|---|
| Studio → launcher | `.odtheme` package | Download from the browser, then USB stick, SD card, download on the unit, or `adb push`. The launcher scans known folders and USB mounts and also accepts the file from a file manager. |
| Launcher → Studio | The active theme, including built-in ones, as `.odtheme` | "Export" in the theme manager writes to shared storage or USB. |
| Launcher → Studio | **Device snapshot** (`.oddevice`): screen size and density, Android version, engine version and capabilities, installed apps with labels and small icons, data keys currently offered | Exported with the theme. Lets the Studio preview at the real resolution, offer the real app list when assigning shortcuts, and warn about unsupported keys. |

Personal assignments made in the Studio (for example "shortcut 3 opens this app") travel in a separate `local/` part of the package. On import the launcher offers to apply them to the current profile. The Studio strips this part when a theme is exported for sharing.

### 6.2 Later: live link

The launcher can run a small web server on the local network, off by default and only while parked. It serves two things:

1. **The Studio itself**, as static files bundled with the launcher. Opening `http://<head-unit>:<port>` on a laptop gives a Studio that matches the launcher's engine version exactly and needs no internet in the garage. This also avoids the browser rule that a secure website may not talk to a plain local address.
2. **A WebSocket channel** with versioned JSON messages:

| Message | Purpose |
|---|---|
| `hello` | versions, capabilities, device snapshot |
| `theme.push` | full package or incremental change for live preview |
| `preview.start`, `preview.stop` | show the pushed theme without activating it |
| `screenshot.request` | returns the real frame, so the Studio can overlay it on its own preview and show differences |
| `data.snapshot` | current values of data keys, to design against real readings |
| `theme.install` | activate after confirmation on the head unit |

Rules: pairing by a code shown on the head unit, a session token afterwards, automatic switch-off, and no message that can trigger a vehicle command. Because a page served over plain HTTP does not get the browser's secure-context features, the Studio's core functions are built without them from the start: file import and export use ordinary file inputs and downloads, storage uses IndexedDB.

A hosted Studio on the public website remains available for designing without a car. It exchanges files.
