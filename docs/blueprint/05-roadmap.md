# 05 — Development roadmap

Status: **agreed on 15 December 2026.** Phase 0 is planned in detail in [06-phase-0-plan.md](06-phase-0-plan.md) and starts on the project owner's go-ahead. What has been built since, measured against this plan: [alpha report](../reports/alpha.md).

## 1. Shape of the plan

Four products have to exist before the idea is proven: an engine, a launcher, a Studio and a theme format. The plan therefore does not build them one after another. It first measures the riskiest assumptions (Phase 0), then cuts the thinnest possible path through all four (Phase 1), then widens the launcher and the Studio side by side (Phases 2 and 3), and closes with the acceptance test from the brief (Phase 4).

```mermaid
flowchart LR
  P0["Phase 0<br/>Prove the risky assumptions"] --> P1["Phase 1<br/>Format v1 and vertical slice"]
  P1 --> P2["Phase 2<br/>Launcher core"]
  P1 --> P3["Phase 3<br/>Studio MVP"]
  P2 --> P4["Phase 4<br/>Round trip, public alpha"]
  P3 --> P4
  P4 --> M1{{"Milestone M1 = MVP<br/>15-step acceptance test passes"}}
  M1 --> P5["Phase 5<br/>Complete launcher and default theme"]
  M1 --> P7["Phase 7<br/>Studio 2"]
  P5 --> P6["Phase 6<br/>Providers and vehicle pages"]
  P6 --> P8["Phase 8<br/>Live link"]
  P7 --> P8
  P8 --> P9["Phase 9<br/>Community"]
  P9 --> P10["Phase 10<br/>Extended modules"]
```

**Complexity scale** used below, as focused full-time work of one experienced developer with AI assistance:

| Class | Rough size |
|---|---|
| S | Days |
| M | 1–3 weeks |
| L | 3–6 weeks |
| XL | 6–10 weeks |

These are planning figures with low confidence. They are re-estimated at the end of Phase 0, when the largest unknowns have numbers. I have not included calendar dates because they depend on how much time is available per week, which I do not know.

## 2. MVP and what comes after

**The MVP is Phases 0 to 4.** It ends when the acceptance test in section 3 passes on real hardware.

| In the MVP | Not in the MVP |
|---|---|
| Launcher as home app on Android 4.1+ | Vehicle data from a real car |
| Engine with frames, text, shapes, icons, images, progress bars; free, row, column and grid layout | Gauges, repeat lists, scroll regions, text input |
| Default theme: Home page and shell (navigation bar) for `ultrawide` and `wide` screens | The other eight reference screens; portrait |
| Modules: clock, date, text, image, shape, shortcut, shortcut grid, connectivity status, now playing with controls, reading (on demo data) | Weather, notifications, maps, parking, climate |
| Built-in data: time, connectivity, apps, media; demo data clearly marked | Provider SDK and external providers |
| Theme import and export by file; device snapshot | Wireless transfer, live preview |
| Validation, transactional activation, fallback chain, rescue screen, restore default | Theme updates, signing, gallery |
| Minimal system screens: theme list, app picker, diagnostics | Full settings, on-device slot editor, palettes and accent picker, profiles |
| Studio with the MVP column of [03-studio.md, section 5](03-studio.md#5-scope-by-release) | Module authoring, variants workflow, motion editor, formula editor |
| Automated comparison of both painters | Device screenshot comparison inside the Studio |

The line is drawn so that the MVP proves the *architecture*: one format, one engine, two painters, a round trip, safe failure. Everything after that is breadth.

## 3. First major acceptance test

Each step of the brief's test, what it proves, and which phase delivers it.

| # | Step | Proves | Delivered in |
|---|---|---|---|
| 1 | Install OpenDashboard on an Android device | Builds for and runs on the target Android versions | 2 |
| 2 | Load the default theme | The default interface is a theme package, not built-in layout | 1, 2 |
| 3 | Open that same theme in the Studio | Launcher export and Studio import; the format survives the trip | 2, 3 |
| 4 | Move the clock | Canvas editing writes constraint boxes | 3 |
| 5 | Replace a module with a music player | Modules are interchangeable documents | 3 |
| 6 | Resize the music player | Modules adapt inside their size rules | 1, 3 |
| 7 | Change typography and colours | Tokens and styles drive appearance | 3 |
| 8 | Assign an installed app to a shortcut | Device snapshot, app slots, personal part of a package | 2, 3 |
| 9 | Preview at different resolutions | Screen classes, uniform scaling, constraints | 1, 3 |
| 10 | Export the theme | Package writer, hashes, validation in the Studio | 3 |
| 11 | Import it into the launcher | Package checks, compile, trial, activation | 2 |
| 12 | Verify that the result matches the browser preview | Shared engine and painter conformance | 1, 4 |
| 13 | Verify that application shortcuts work | Action dispatcher, app catalog | 2 |
| 14 | Restart the device; layout persists | Profile store, compiled cache, start sequence | 2 |
| 15 | Restore the original default theme | Built-in theme is immutable and always available | 2 |

Definition of "matches" for step 12: the display list computed on the device and in the Studio for the same theme, viewport and data is identical, and a screenshot of each agrees within the pixel tolerance calibrated in Phase 0, with no element displaced by more than one device pixel.

The test is run on the head unit and on one current Android device, and recorded.

---

## 4. Phases

### Phase 0 — Prove the risky assumptions

Detailed plan: [06-phase-0-plan.md](06-phase-0-plan.md).

| | |
|---|---|
| **Objective** | Replace the largest assumptions with measurements before anything is built on them. Code written here is disposable. |
| **Features** | None visible to users. |
| **Technical tasks** | **0.1 Toolchain:** a Kotlin app built with the current Android Gradle Plugin for API 16 runs on the API 16 emulator and on the head unit; coroutines and the JSON library work on the old runtime; method count and need for multidex are known. The first half of this was checked while writing the blueprint, see [04-engineering.md](04-engineering.md#11-toolchain-check).<br>**0.2 Shared engine:** a miniature engine (parse a 20-node fixture, lay it out, emit a display list) in Kotlin Multiplatform for JVM and JS, called from a TypeScript page. Measure bundle size, call overhead and layout time.<br>**0.3 Text:** render the reference design's clock and reading styles with engine-computed glyph positions and with platform measurement, on Android 4.x, a current Android, Chrome, Firefox and Safari. Compare positions and pixels. Decide the text approach and the pixel tolerance.<br>**0.4 Rendering on the head unit:** a 200-node scene with a ticking clock and a value changing ten times per second, drawn through the layer strategy. Measure frame times, time to first frame and memory.<br>**0.5 Head unit behaviour:** can a third-party app become and stay the home app; what happens at ignition off and on; storage and USB paths; which system broadcasts arrive; a read-only look at what the vendor's vehicle service exposes.<br>**0.6 Project setup:** repository structure, licences, CI skeleton, contribution guide, one decision record per agreed decision. |
| **Dependencies** | Answers to the questions in the README (given on 15 December 2026). Physical access to the head unit. |
| **Deliverables** | A short report with the numbers from each spike. Decision records. A repository in which empty modules build and test in CI. |
| **Acceptance criteria** | Every spike ends with a written pass or fail against a budget agreed at the start of the phase. Proposed budgets: engine JavaScript bundle at most 600 KB compressed; layout of 500 nodes within 4 ms on a laptop and 16 ms on the head unit; text positions within half a device pixel between platforms; a single-layer update within one frame (16 ms) on the head unit; first frame within 1.5 s of process start on the head unit. Decisions D3 and D9 are confirmed or replaced in writing. |
| **Estimated complexity** | M |
| **Potential risks** | The head unit does not let a third-party app be the home app (fallback: vendor-specific workaround, documented, or running as a normal app started at boot). Kotlin Multiplatform misses its budgets (fallback: two engines behind the same fixtures; Phase 1 and 3 estimates grow). Old emulator images behave differently from the real unit (the real unit is the reference). |

### Phase 1 — Theme format v1 and a vertical slice

| | |
|---|---|
| **Objective** | One small theme, rendered by the real engine through both painters, compared automatically. The thinnest complete path through format, engine, Android and browser. |
| **Features** | Theme format v1 draft with frames, text, shapes, icons, images and progress bars; free, row, column and grid layout; tokens; bindings; visibility conditions and rules; screen classes. Package reading. Validation with located messages. Data simulator with three scenarios. |
| **Technical tasks** | Write the format specification and JSON Schema. Engine: model, parser, migration framework (empty), validator, token resolution, expression parser and evaluator, layout, text layout including pair kerning from the font (decision record 0018), display list, hit testing. Android painter and a bare test activity. Canvas 2D painter and a bare preview page. About thirty conformance fixtures including invalid ones. Golden-image pipeline in CI for both painters. Command-line tool to validate and pack themes. First hand-written version of the default theme's Home page and shell for the `ultrawide` class, with the bundled font. |
| **Dependencies** | Phase 0 results. |
| **Deliverables** | Specification v1 draft. Engine 0.1 as Gradle module and npm package. Preview page. Android test app. CI comparison report. |
| **Acceptance criteria** | The Home page renders from the same package on the head unit, on a current Android device and in the browser. Display list hashes are equal across platforms for every fixture. Image differences are within tolerance for every fixture. Every invalid fixture is refused with the expected message. |
| **Estimated complexity** | L |
| **Potential risks** | The format grows beyond the list (answer: anything not needed for the Home page waits). Text layout takes longer than planned. Golden-image tests are flaky across emulator versions (answer: pin images, compare display lists as the strict check). |

### Phase 2 — Launcher core

| | |
|---|---|
| **Objective** | A home app that shows the default theme with real data, launches apps and cannot be broken by a theme. |
| **Features** | Home role and automatic start. App catalog and launching. Built-in providers: time, connectivity, apps, media (controls everywhere, titles where Android allows), demo. Actions: navigation, launch, media, system. Pages and shell with press feedback and enter transitions. Profile store. Theme import from file and USB. Transactional activation, fallback chain, rescue screen, reserved gesture. Minimal system screens: theme list with import, activate, export and restore default; app picker for slots; diagnostics. Device snapshot export. Wake routine. |
| **Technical tasks** | Scene runtime with layers and frame loop. Input dispatch through the engine's hit test. Data hub with subscription by visible keys, rate limits and staleness. Action dispatcher with classes. Theme manager with package safety checks, isolated image decoding, compile cache and trial rendering. Crash-loop detection. Atomic profile storage. App icon cache. Demo badge. Start-time and frame-time logging. |
| **Dependencies** | Phase 1. |
| **Deliverables** | Installable alpha APK. A written test protocol for the head unit. |
| **Acceptance criteria** | Set as home app on the head unit and on a current device. Starts into Home; the clock runs; connectivity icons follow reality; shortcuts launch apps; media controls work. A deliberately broken theme file is refused and the active theme stays. With a fault injected into the engine for one theme, the launcher returns to the previous theme by itself, and to the rescue screen when the default is also made to fail. Layout and assignments survive a reboot and an ignition cycle. First frame within the Phase 0 budget. |
| **Estimated complexity** | L |
| **Potential risks** | Vendor firmware quirks around home apps, suspend and storage. Media information on Android 4.x is limited to what players broadcast. Memory pressure from other head-unit apps. |

### Phase 3 — Studio MVP

Can run in parallel with Phase 2; both depend only on Phase 1.

| | |
|---|---|
| **Objective** | Open the default theme in the browser, change it, and export a valid package. |
| **Features** | The MVP column of [03-studio.md, section 5](03-studio.md#5-scope-by-release). |
| **Technical tasks** | `studio-core`: document store, commands, history, selection, snapping, transforms. Engine integration and Canvas 2D painter. Editing overlay. Panels: modules, components, layers, pages, assets; properties for box, appearance, typography, data, actions, visibility; theme settings for colours and text styles. Pickers for data keys, actions and apps (from a device snapshot). Device presets. Simulation scenarios. Import and export with hashing. Autosave to IndexedDB. Problems panel fed by engine validation. End-to-end tests. Static hosting. |
| **Dependencies** | Phase 1. Device snapshot format from Phase 2 (can be agreed early). |
| **Deliverables** | Hosted Studio. A short user guide that walks through the acceptance workflow. |
| **Acceptance criteria** | An automated browser test performs steps 3 to 10 of the acceptance test. Exporting and re-importing a theme yields the same document. Every exported package passes the command-line validator. Undo returns the document exactly to its previous state for every command (property-based test). |
| **Estimated complexity** | XL |
| **Potential risks** | Editor scope: snapping, multi-selection transforms and arranged containers have many edge cases (answer: the scope table is the contract). Engine performance in JavaScript while dragging (answer: measured in Phase 0; incremental layout if needed). |

### Phase 4 — Round trip and first public alpha (Milestone M1)

| | |
|---|---|
| **Objective** | Pass the complete 15-step acceptance test on real hardware and publish the result. |
| **Features** | Whatever the first full run shows to be missing. Applying the personal part of a package (app assignments) on import. A documented procedure and script to capture a device screenshot and compare it with the Studio rendering. Release build through the existing release workflow. |
| **Technical tasks** | Run the test end to end, fix, repeat. Write user documentation: install, set as home, import a theme, recover. Write contributor documentation: build, test, add a fixture. Publish format specification v1.0 only after the round trip has passed. |
| **Dependencies** | Phases 2 and 3. |
| **Deliverables** | Public alpha: APK, hosted Studio, specification 1.0, default theme, recorded acceptance run. |
| **Acceptance criteria** | All 15 steps pass on the head unit and on one current Android device. |
| **Estimated complexity** | M |
| **Potential risks** | Differences that only show on the real panel. Pressure to add features before publishing. |

---

### Phase 5 — Complete launcher and default theme

| | |
|---|---|
| **Objective** | Everything a daily-use launcher needs that does not depend on vehicle data, and the rest of the reference design that does not either. |
| **Features** | Engine: repeat lists, scroll regions, text input, gauges, page swiping. Default theme: Apps page with search and choosing navigation-bar apps; Settings; Theme screen with palettes and accents; the slot editor ("Edit Home"). Favourites, folders, custom shortcuts, custom icons. Several profiles. Day and night. Units and clock format. Reduce motion. Translations (launcher strings and theme strings). `wide` class polished; more resolutions verified; portrait class. Profile backup and restore to a file. Optional weather provider. |
| **Technical tasks** | New node types with fixtures. Overlay storage for on-device edits. System screens as built-in documents. String tables. TLS configuration and bundled trust store for old Android (needed by weather). |
| **Dependencies** | M1. |
| **Deliverables** | Beta APK suitable for daily use without vehicle integration. |
| **Acceptance criteria** | The five non-vehicle reference screens are reproduced by the default theme. A second person can install, set up and use the launcher from the documentation alone. Theme update keeps on-device changes. |
| **Estimated complexity** | L |
| **Potential risks** | Lists and scrolling are the first real performance test with many nodes. Text input over a custom scene has platform quirks on old Android. |

### Phase 6 — Providers and vehicle pages

| | |
|---|---|
| **Objective** | Real vehicle data without vehicle code in the launcher. |
| **Features** | Provider SDK with documentation and a template project. Provider management: discovery, enabling, preference order, permissions. Commands with approval. Warning overlay. The demo provider as an external sample. A first real provider for the project owner's car, in its own repository. A generic provider for Bluetooth OBD-II adapters. A GPS-based speed provider. Default theme: Climate, Vehicle, Parking and Signals pages; signal tile for provider-specific keys. |
| **Technical tasks** | AIDL interface and versioning. Caller verification. Batching and back-pressure across the process boundary. Reconnection. Catalog extension for climate, doors, tyres, parking sensors with their VSS references. Value checking. |
| **Dependencies** | Phase 5 (repeat and scroll for lists; settings for provider management). Phase 0.5 findings about the vendor service. |
| **Deliverables** | SDK release. Two working providers. Integration guide for community authors. |
| **Acceptance criteria** | With no provider enabled, every vehicle module shows "not available" and nothing else changes. Enabling the demo provider shows values and the demo badge. On the owner's car, the reference Home readings show live values. Killing a provider process degrades its values within the stale time and recovers on restart. A command cannot be sent by a theme without approval. |
| **Estimated complexity** | L to XL, mostly depending on how accessible the car's data is |
| **Potential risks** | Vendor services are undocumented, differ per firmware, and may need system privileges. Commands that affect the vehicle carry safety and liability weight; the first release may be read-only. |

### Phase 7 — Studio 2

Can start after M1, in parallel with Phases 5 and 6.

| | |
|---|---|
| **Objective** | Make the Studio sufficient to create a theme from nothing, including its own modules. |
| **Features** | Save as module with parameters; module packs. Screen-class variant workflow and the compare board. Rules editor and formula editor with completion. Motion editing. Asset pipeline: web-font conversion, SVG clean-up report. Problems checks for touch size, contrast and coverage. Templates. Two further example themes, one futuristic and one classic analog, to prove the range of the format. |
| **Dependencies** | M1. Gauges from Phase 5 for the analog example. |
| **Deliverables** | Studio beta. Three themes of clearly different character running on the same launcher. Theme author guide. |
| **Acceptance criteria** | A designer who has not seen the code builds a new theme with a custom module from the guide. The three example themes pass validation and conformance. |
| **Estimated complexity** | XL |
| **Potential risks** | Component overrides and variants are where design tools become complicated; keep to parameters and box overrides until real demand appears. |

### Phase 8 — Live link

| | |
|---|---|
| **Objective** | Design with the car as a second screen. |
| **Features** | Launcher web server with pairing, parked-only. Studio served by the head unit. Push preview, install after confirmation, device screenshot with difference view, live data snapshot. Wireless theme transfer comes with it. |
| **Dependencies** | Phases 6 and 7 are helpful, not required. |
| **Deliverables** | Launcher and Studio releases with the link. Protocol documentation. |
| **Acceptance criteria** | A change in the Studio appears on the head unit within a second on a local network. No link message can trigger an action. The link switches itself off. |
| **Estimated complexity** | M to L |
| **Potential risks** | Head units' network setups (hotspot client isolation, no Wi-Fi at all). Browser restrictions on local connections for the hosted Studio. |

### Phase 9 — Community

| | |
|---|---|
| **Objective** | Sharing themes and modules without the project running servers it cannot afford. |
| **Features** | A gallery built as a static index from a git repository with reviewed submissions. Browse and install from the Studio and, where the device's network stack allows, from the launcher. Publisher identity and package signing. Update notices and one-tap update that keeps personal changes. Theme guidelines and review checklist. |
| **Dependencies** | Phase 5 (updates with overlays), Phase 7 (authoring). |
| **Deliverables** | Gallery site and index format. Submission process. |
| **Acceptance criteria** | A theme goes from pull request to installable on a head unit without manual file handling. A tampered package is refused. |
| **Estimated complexity** | L |
| **Potential risks** | Moderation workload. Licences of fonts and artwork in submissions. Malicious assets aimed at unpatched devices. |

### Phase 10 — Extended modules (open-ended)

Candidates, each its own small project behind a capability flag: host for Android app widgets; map view on Android 5+; notifications on Android 4.3+; navigation data from apps that expose it; Lottie playback; complex-script text; background blur on Android 12+; optional cloud sync of profiles; investigation of code-rendered third-party modules.

## 5. Where the brief's future features land

| Future feature | Phase |
|---|---|
| Theme sharing | Files from M1; gallery in 9 |
| Backup and restore | 5 |
| Multiple languages | 5 |
| Community-created vehicle integrations | 6 |
| Third-party module SDK | Declarative modules in 7; providers in 6; code-rendered modules investigated in 10 |
| Module marketplace | Packs in 7; listing in 9 |
| Wireless theme transfer | 8 |
| Live preview on a connected head unit | 8 |
| Community theme gallery | 9 |
| Automatic theme updates | 9 |
| Cloud synchronisation | 10, optional |

The architecture keeps each of these possible without redesign: immutable themes with overlays (updates, sync, backup), stable ids (updates), hashes in the manifest (signing), a static Studio (served by the head unit), the provider interface (integrations), and capability flags (new node types).

## 6. Working agreements

- Each phase begins with a short review of its plan against what the previous phase learned, and ends with a demonstration against its acceptance criteria.
- A changed decision gets a decision record that states what changed and why.
- No phase is built on an assumption an earlier phase was meant to measure.
- The format specification reaches 1.0 only after the round trip has passed. Before that it may change without migration.
- Work that affects what a driver sees while moving (warnings, edit restrictions, demo marking) is reviewed with that use in mind before release.
