# 06 — Phase 0 plan: prove the risky assumptions

Status: **proposed, 15 December 2026.** Phase 0 starts when the project owner gives the go-ahead and agrees the budgets in [section 3](#3-budgets). Terms are defined at the top of [01-architecture.md](01-architecture.md).

This plan details Phase 0 of the [roadmap](05-roadmap.md#phase-0--prove-the-risky-assumptions). It adds nothing to the phase's scope. Where it proposes a criterion the roadmap did not contain, the table in section 3 says so.

## 1. Purpose and rules

The architecture rests on five assumptions that nobody has measured yet. Phase 0 replaces each with a number, on the real head unit wherever the number depends on it.

Rules for the phase:

- **Spike code is disposable.** It lives under `spikes/`, each spike as a self-contained build, so that it cannot shape the product's structure. The folder is removed when Phase 1 starts. The report keeps the numbers.
- **No product code.** No format specification, no engine module beyond the miniature in spike 0.2, no Studio interface. The only lasting outputs are the report, the updated decision records and the repository setup from task 0.6.
- **Each spike ends with a written pass or fail** against the budget agreed at the start.
- **A missed budget does not trigger a fallback automatically.** The report states the miss, the likely cause and the cost of fixing it. The project owner decides.
- **The head unit is the reference.** Emulator numbers are accepted for "does it run", never for "is it fast enough".
- **Everything on the head unit happens with the vehicle parked.** Nothing is written to system partitions, root access is neither needed nor requested, and no vendor service is called.

## 2. The spikes at a glance

| # | Question | Decision it confirms | Needs the head unit | Size |
|---|---|---|---|---|
| 0.1 | Does a Kotlin app with the libraries we want run on Android 4.1 and on the head unit? | [0001](../adr/0001-minimum-android-api-16.md) | For the final run | 0.5–1 day |
| 0.2 | Can one Kotlin Multiplatform engine serve Android and the browser, small enough and fast enough? | [0003](../adr/0003-shared-engine-kotlin-multiplatform.md) | For timing | 3–4 days |
| 0.3 | Can text be placed identically on Android 4.x, current Android and browsers, and does it look good? | [0009](../adr/0009-engine-owned-text-layout.md), tolerance for [0017](../adr/0017-mvp-acceptance.md) | For the visual judgement | 3–4 days |
| 0.4 | Is the layer strategy fast enough on the head unit? | [0002](../adr/0002-own-scene-renderer.md) | Entirely | 2 days |
| 0.5 | How does the head unit behave as a home for a third-party launcher? | Phase 2 planning, [0016](../adr/0016-vehicle-data-after-mvp.md) | Entirely | 1 day plus sessions |
| 0.6 | Project setup: a repository in which empty modules build and test | [0013](../adr/0013-licence-apache-2.md), [0014](../adr/0014-one-repository.md) | No | 1–2 days |
| | Report, decision-record updates, re-estimate of the roadmap | | | 1 day |

Total: about 12 to 15 working days, the upper half of the roadmap's "M". This is a low-confidence figure. Elapsed time depends mainly on when the head-unit sessions can take place.

## 3. Budgets

The roadmap says budgets are agreed at the start of the phase. This is the proposal.

| Spike | Measure | Budget | Origin |
|---|---|---|---|
| 0.1 | Release build of the probe with coroutines and a JSON reader runs on the API 16 emulator and on the head unit, with no class rejected by the runtime's verifier | Pass or fail | Roadmap |
| 0.1 | Dex files | One | Blueprint, performance section |
| 0.1 | Method references in the shrunk probe | At most 32,768, half the limit of one dex file | **New** |
| 0.2 | Engine JavaScript bundle, production build, gzip | ≤ 600 KB | Roadmap |
| 0.2 | Layout and emission for 500 nodes, desktop browser, median | ≤ 4 ms | Roadmap |
| 0.2 | Layout and emission for 500 nodes, head unit, median after warm-up | ≤ 16 ms | Roadmap |
| 0.2 | Display list for each fixture: identical bytes from the desktop JVM, Android's runtime and each browser engine | Identical | **New** (the roadmap asks for this from Phase 1 on) |
| 0.3 | Glyph positions between platforms, for every test style and scale | Within 0.5 device pixels | Roadmap |
| 0.3 | Running clock | No digit changes width or shifts its neighbours | **New** |
| 0.3 | Thin weights on the head unit's panel | Judged acceptable by the project owner | **New** |
| 0.4 | Redraw of one layer after a value change, head unit, 95th percentile | ≤ 16 ms | Roadmap |
| 0.4 | Process start to first frame, head unit | ≤ 1.5 s | Roadmap |
| 0.5 | — | Findings only | |

Recorded without a budget, because they inform later phases: brotli size, engine start time in the browser, cold first layout on the head unit, frame intervals during press feedback and page transitions, memory in steady state, idle processor load.

One caveat on the first-frame number: the spike measures a minimal app with a precompiled display list. The real launcher does more before its first frame, so the spike gives a lower bound. The report adds the engine's cold-start time from spike 0.2 to give a combined estimate.

## 4. What is needed from the project owner

| Need | For | Detail |
|---|---|---|
| Go-ahead and agreement on the budgets above | Starting | |
| Access to the head unit, two sessions of one to two hours | 0.1, 0.2, 0.3, 0.4, 0.5 | See [section 7](#7-head-unit-sessions). A third session is likely if something has to be re-run. |
| How the head unit can be reached | Planning the sessions | Is it in the car or on a bench? Does `adb` work over USB or the network? Can apps be installed from a USB stick ("unknown sources")? |
| A USB stick | Sessions | The spike apps write their results to it, so the sessions work without `adb`. |
| A current Android device, if one is at hand | 0.3, later acceptance | Otherwise the API 37 emulator on the development computer stands in for Phase 0. |
| An Apple device, if one is at hand | 0.3 | For a real Safari run. Without one, Safari is covered by a substitute WebKit build, which does not render text the way Safari on Apple systems does. |
| The exact application id | 0.6, not blocking | See [decision record 0015](../adr/0015-application-identity.md). Spike code uses throwaway ids. |
| A decision on where spike code is committed | 0.6 | Proposal: on `v2-rework`, under `spikes/`. |

## 5. Order of work

| Stage | Work | Needs |
|---|---|---|
| 1 | 0.6 first half: make the skeleton build, add licence and contribution guide. 0.1 on the emulator. Prepare the head-unit probe for session A. | Go-ahead |
| 2 | **Head-unit session A:** spike 0.5 checklist, final run of 0.1. | Head unit |
| 3 | 0.2 on desktop, browsers and emulator. 0.3 on browsers and emulators. Prepare the measurement apps for session B. | — |
| 4 | **Head-unit session B:** timing run of 0.2, visual judgement of 0.3, all of 0.4, ignition-cycle observations. | Head unit |
| 5 | 0.6 second half: module skeleton and CI, shaped by what 0.2 decided. Report. Decision-record updates. Roadmap re-estimate. Review of the Phase 1 plan. | — |

Stage 3 does not wait for stage 2. Session A comes early because its findings (how the unit is reached, whether it accepts a third-party home app) affect everything after it.

## 6. The spikes in detail

### Spike 0.1 — Toolchain on old Android

**Question.** Does the current toolchain produce a Kotlin app, with the libraries the launcher needs, that runs on Android 4.1 and on the head unit?

**Already known.** A Kotlin activity without AndroidX builds for `minSdk 16` with Android Gradle Plugin 9.3.3 and runs on the Android 4.1.2 emulator ([engineering 1.1](04-engineering.md#11-toolchain-check)). The committed skeleton does not build.

**Still to find out.**

| Item | How |
|---|---|
| Coroutines on the old runtime | The probe runs a small workload: launch, delay, a channel, switching between a background thread and the main thread. |
| JSON reading on the old runtime | The probe parses a 100 KB document with kotlinx.serialization and with a small hand-written reader. Record time and method count for each. |
| Shrunk release build | Build with code shrinking enabled. Record APK size, number of dex files and method references. |
| Verifier behaviour | Read the device log for classes the old runtime rejects. Establish the rule for code that touches newer platform APIs (kept in separate classes, loaded only behind a version check). |
| Automated tests on API 16 | Decide between pinned old test libraries, a small own runner, and tests driven from the computer through `adb`. Current AndroidX test libraries do not support API 16. |
| The head unit itself | Install and run the same APK there. |

**Pass.** The budgets in section 3.

**If it fails.** A failing library is replaced (a hand-written JSON reader, plain threads and handlers in place of coroutines). A failure of the toolchain itself would reopen decision 0001. Given the result so far, I consider that unlikely.

**Output.** The dependency list for the launcher with a reason for each entry, and the test approach for old Android.

### Spike 0.2 — Shared engine

**Question.** Can an engine written once in Kotlin Multiplatform run in the launcher and in the Studio within the budgets, with identical results?

**First step.** Read the current Kotlin documentation for the JavaScript target: export interface, TypeScript typings, number types, bundle optimisation. The blueprint's statements about these were checked in December 2026, and this area moves.

**What is built.** A miniature engine in `spikes/engine-kmp`, targets JVM and JavaScript:

| In the miniature | Left out |
|---|---|
| Read a theme document from JSON | Validation messages, migration |
| Resolve tokens | Components, variants, rules |
| Boxes with two of three values per axis, percentages, "hug" for text and arranged containers | Grid |
| Containers: free, row, column | Animation, hit testing |
| Templates with one formatting function | The full expression language |
| Emit a display list: rectangles, rounded rectangles, lines, glyph runs, layer boundaries | Images, icons, shadows |

Around it: a hand-written TypeScript wrapper with four calls (load theme, set viewport, set data, produce frame), a bare web page that draws the list on a canvas, and a bare Android activity that does the same.

**Fixtures.**

| Fixture | Content | Use |
|---|---|---|
| F20 | 20 nodes modelled on a corner of the reference Home page | Correctness, cold start |
| F500 | 500 generated nodes, depth up to 8, mixed containers, 100 text nodes | The budgeted measurement |
| F2000 | 2,000 nodes, the format's limit per page | Recorded only |

**Measurements.**

| Measure | Where | Method |
|---|---|---|
| Bundle size | Build output | The engine's JavaScript alone, production build, as gzip and brotli. Also the size a minimal consumer ends up with. |
| Engine start | Chrome, Firefox, a WebKit build | Time from loading the module to the first frame of F20. |
| Layout and emission, F500 | Same browsers; desktop JVM; API 16 emulator; head unit | 200 warm-up runs, then 1,000 measured. Median and 95th percentile. In browsers, timed in batches of 100, because browser clocks are deliberately coarse. |
| Cold first layout | Head unit | The first run after process start. This matters for start-up, where nothing is warmed up. |
| Update after one value change | All | Time to re-emit only the affected layer. |
| Boundary cost | Browsers | Handing over a 5,000-operation display list as a typed array and as JSON text. |
| Identical results | All | Hash of the display list bytes for every fixture on every platform. |
| Working conditions | Development computer | Build time of the JavaScript target, source maps, debugging in the browser, quality of the generated typings. Recorded in words. |

**Working rule to be tested: one number type and a rounding grid.** Identical display lists need identical arithmetic. As far as I know, Kotlin's 32-bit `Float` behaves like an ordinary 64-bit JavaScript number on the JavaScript target, so single-precision arithmetic would give different results on the two sides. The spike therefore uses 64-bit numbers throughout, restricts layout to operations that are defined exactly (add, subtract, multiply, divide, minimum, maximum, rounding), and emits geometry as integers in sixty-fourths of a design unit. Rotation is passed to the painter as an angle and never computed in the engine. The spike confirms whether this is sufficient, and whether 64-bit integers must be avoided in hot paths on the JavaScript side.

**Pass.** The budgets in section 3.

**If it fails.**

| Miss | First response | Fallback |
|---|---|---|
| Bundle too large | Replace the JSON library with the hand-written reader, check what the optimiser keeps | Owner's decision on a higher budget or two engines |
| Too slow in the browser | Profile; layout that recomputes only what changed | Two engines |
| Too slow on the head unit | Profile; avoid allocation in the hot path | Affects both options equally, since the fallback's Android engine is also Kotlin. The design would need a cheaper layout. |
| Results differ | Find the operation that differs and remove it from the engine's vocabulary | Compare with a tolerance; weakens decision 0017's strict check |

The fallback, two engines behind one conformance suite, would roughly double the engine work in Phases 1 and 3. The roadmap would be re-estimated.

**Output.** Decision record 0003 confirmed or superseded, the boundary design for Phase 1, and the choice of JSON reader.

### Spike 0.3 — Text

**Question.** Which way of placing and drawing text gives the same result on Android 4.x, current Android and browsers, and does it look good on the head unit's panel?

**Candidates.**

| | Positions decided by | Drawn by | Expectation |
|---|---|---|---|
| A | Each platform | Each platform, whole strings | Simplest. Likely to differ: browsers apply kerning that cannot be switched off reliably in canvas text, and old Android offers neither letter spacing nor fixed-width digits. |
| B | The engine, from the font file's glyph widths | Each platform, glyph by glyph at given positions | The recommended approach. Open: whether platforms snap glyphs to whole pixels, and what glyph-by-glyph drawing costs. |
| C | The engine | The engine's own outlines from the font file, drawn as paths | Full control and the same outline everywhere. Loses the platform's small-size tuning. A candidate for large text only. |

The simplest candidate that passes is chosen. A mix is possible: C for large display text, B for the rest.

**What is built.** A font-table reader in the miniature engine (character-to-glyph map, advances, vertical metrics, and outlines for candidate C), and a test card renderer for Android and for the browser.

**Test card.**

| Style, taken from the reference design | Sample |
|---|---|
| Clock: 128 units, weight 200, tight tracking, fixed-width digits | `12:47`, and every minute from `00:00` to `23:59` for the jitter test |
| Reading: 88 units, weight 200, fixed-width digits | `88`, `104`, `7.5` |
| Caption: small, medium weight, wide tracking, capitals | `RANGE`, `FUEL` |
| Body: 24 units, regular | A sentence with accented letters |
| Fallback | One line each of Chinese and Arabic. Recorded only: what does each platform do? |

Each at three scale factors (0.8, 1.0, 1.5), because fractional scaling is where rounding shows.

**Platforms.** API 16 emulator, the head unit, a current Android (device or emulator), Chrome, Firefox, and Safari or its substitute.

**Measurements.**

1. **Positions.** For each glyph, the left and right ink edges and the baseline are measured from the rendered bitmap and compared with the engine's prediction and between platforms.
2. **Pixels.** Bitmaps from different platforms are compared after allowing for anti-aliasing. The result is a distribution of differences between correct renderings.
3. **Sensitivity.** One element is deliberately moved by one pixel. The comparison must detect it.
4. **Jitter.** The clock runs through a day; no digit may change the width of the line.
5. **Appearance.** The test card on the head unit's panel, photographed, judged by the project owner.
6. **Cost.** Time to draw the test card with each candidate on the head unit, for spike 0.4.

**Specific things to settle.**

- Whether fixed-width digits are done by giving every digit the same advance and centring the normal glyph in it. Drawing a font's own alternative digit glyphs would need drawing by glyph number, which Android offers only from version 12.
- Whether glyph positions are rounded to whole device pixels or kept fractional.
- Whether Android 4.x renders both outline formats found in OTF and TTF files, or whether version 1 must restrict fonts to TrueType outlines.
- Which of the font's vertical metrics define line height.

**Pass.** The budgets in section 3, for the chosen candidate.

**If it fails.** If no candidate reaches half a pixel, the report gives the best achievable figure and the tolerance of decision 0017 is set accordingly, with the owner's agreement. If glyph-by-glyph drawing looks worse than whole strings on the panel, candidate C for display sizes is the next option.

**Output.** Decision record 0009 confirmed or revised. The pixel tolerance and comparison method for decision record 0017. The font restrictions for format version 1.

### Spike 0.4 — Rendering on the head unit

**Question.** Does drawing a display list through one View per layer meet the frame and start-up budgets on the head unit?

**What is built.** A self-recording Android app in `spikes/render-android`. One button runs every experiment and writes a result file and screenshots to the USB stick. A full run takes under five minutes.

**Scene.** 200 nodes at the density of the reference Home page: about 60 text runs, 100 rectangles and lines, 40 icon paths. The display list is prepared in advance, so the measurement isolates drawing.

**Experiments.**

| # | Experiment | Measure |
|---|---|---|
| E1 | Cold start to first frame, after a forced stop and after a reboot | Milliseconds from process start |
| E2 | Clock changing once per second | Redraw time of its layer |
| E3 | A value changing ten times per second, once in a small layer of its own and once inside a large shared layer | Redraw time |
| E4 | Press feedback: scale and fade on one View for 160 ms | Frame intervals, dropped frames |
| E5 | Page transition: two full-screen layers moving and fading for 300 ms | Frame intervals, dropped frames |
| E6 | Nothing changes for 60 seconds | Processor load |
| E7 | 5, 20 and 50 layers | Memory in steady state |

**Variants.** Hardware acceleration on and off. Hardware layers always, never, and only during animation. Text drawn by the candidate chosen in spike 0.3 and as whole strings.

**Also recorded.** Graphics chip and driver strings, the largest texture the chip accepts (a layer wider than this cannot be accelerated), and the runtime's memory limits per app.

**Pass.** The budgets in section 3, with the best variant.

**If it fails.** There is no cheap alternative renderer, so a failure means finding out which part is slow and designing around it: fewer and smaller layers, cached bitmaps for static content, simpler motion on this class of device. The report would say what the default theme can afford. If even a static scene with one changing value misses the budget, the layer design itself needs rework before Phase 1, and I would say so plainly.

**Output.** The layer strategy for Phase 1, and whether transitions are on by default on this class of device.

### Spike 0.5 — Head unit behaviour

**Question.** What does the launcher have to live with on this head unit?

**Method.** A checklist worked through in session A, with a small probe app and `adb` where available. Nothing is changed permanently.

| Area | What is checked |
|---|---|
| Device facts | Android version, processor, memory, per-app memory limit, graphics chip, screen size and density, free storage. |
| Usable screen | Whether the full 1920 × 720 is available to an app, or whether a system bar takes part of it. The reference design assumes the full height. |
| Touch panel | How many simultaneous touches it reports. The reserved gesture in the blueprint uses three fingers; if the panel reports fewer, the gesture must change. |
| Installing | From a USB stick, through `adb`, or both. |
| Home role | Does the system offer the probe as home app? Does the choice survive a reboot? Does the firmware put its own launcher back? What do the hardware Home key and steering-wheel keys do? |
| Ignition | What happens at ignition off and on: full shutdown, sleep, or something between. Which broadcasts arrive. Whether the app's process survives. Whether the clock stays correct. |
| Storage | Paths of internal storage, SD card and USB sticks. Whether mount events arrive. |
| Media | Which players are installed, whether they announce titles, whether they respond to media keys sent by another app. |
| Connectivity | Whether Wi-Fi and Bluetooth state can be read through Android's own interfaces. On many head units Bluetooth is handled outside Android. |
| Screenshots | Whether a true screenshot can be taken through `adb`. The acceptance test needs one. |
| Vendor vehicle service | Which vendor packages and services exist, what they declare publicly, which broadcasts appear while the climate controls are used. **Observation only:** nothing is called, and the vendor's code is not taken apart. |

**Safety.** Before the probe is set as home app, the way back is verified: the stock launcher stays installed, the probe shows buttons for the stock launcher and Android's settings, and the probe can be removed. Clearing the default afterwards restores the original state.

**Privacy.** Raw device dumps can contain serial numbers, network addresses and the list of installed apps. They are kept in a folder that is excluded from version control. The report contains only what the plan needs.

**If it finds a blocker.** If the firmware does not let a third-party app stay the home app, the roadmap's fallback applies: a documented vendor-specific workaround, or running as a normal app that is started at boot.

**Output.** A device profile in the report, the corrected list of assumptions for Phase 2, and a first written test protocol for the head unit.

### Task 0.6 — Project setup

**First half, at the start of the phase.**

- Replace the skeleton's dependencies and theme resources so that the repository builds. Today it does not.
- Add `LICENSE` (Apache-2.0), a short root `README.md`, and `CONTRIBUTING.md` with the sign-off rule.
- Add `spikes/` with a note that its content is disposable.
- Exclude raw device dumps and build output from version control.
- Commit the blueprint and the decision records, when the project owner says so.

**Second half, after spike 0.2.**

- Create only the modules Phase 1 needs, empty but building and tested: `engine`, `app`, `android/painter`, `tools/odtheme-cli`, the `spec/` folders, and the `studio/` workspace with the canvas painter package and a preview page. Other modules from the [proposed structure](04-engineering.md#12-proposed-structure) are added in the phase that fills them.
- Continuous integration: engine tests on JVM and JavaScript, Android build, Studio build and tests. Find out whether an API 16 emulator runs on the hosted build machines. If it does not, old-Android runs stay local for now and the report says so.
- Keep and adapt the existing release workflow.
- Formatting checks: ktlint for Kotlin, ESLint and Prettier for TypeScript.
- Set the application id, if decided by then.

**Done when.** A fresh clone builds and tests with one command per toolchain, and the same runs in continuous integration.

## 7. Head-unit sessions

Both sessions are designed to work without a computer connection: the spike apps record their own results to the USB stick. Where `adb` is available it saves time and adds log output.

**Session A, one to two hours.**

1. Establish how apps get onto the unit.
2. Device facts, usable screen, touch points.
3. Install the probe from spike 0.1. Confirm it runs.
4. Home role: choose the probe, reboot, check, restore.
5. Storage paths with the USB stick inserted.
6. Media and connectivity checks.
7. Screenshot check.
8. Vendor services: observation while using the climate controls.
9. One ignition cycle with the probe logging.

**Session B, one to two hours.**

1. Engine timing app from spike 0.2: one run, results to the stick.
2. Text card from spike 0.3: display, photograph, owner's judgement of each candidate.
3. Rendering app from spike 0.4: full run, twice.
4. Cold start after a reboot, three times.
5. Anything left open from session A.

A third session is likely for re-runs after fixes.

## 8. Deliverables and exit

| Deliverable | Where |
|---|---|
| Report with every number, pass or fail per budget, and the device profile | `docs/reports/phase-0.md` |
| Decision records 0003 and 0009: confirmed, revised or superseded | `docs/adr/` |
| Decision record 0017: tolerance and comparison method filled in | `docs/adr/` |
| Decision record 0015: exact application id, if decided | `docs/adr/` |
| Roadmap: Phases 1 to 4 re-estimated with the measured figures | `05-roadmap.md` |
| Repository in which the Phase 1 modules build and test, locally and in continuous integration | Repository root |

Phase 0 ends with a walk-through of the report against the budgets. Phase 1 starts after the project owner has seen it and after its plan has been reviewed against what Phase 0 found.

## 9. Risks specific to this phase

| Risk | Effect | Response |
|---|---|---|
| The head unit is hard to reach, or sessions are far apart | Elapsed time grows; stages 2 and 4 wait | Self-recording apps; everything else proceeds in the meantime. |
| The firmware refuses a third-party home app | The launcher's basic premise on this unit | Roadmap fallback. Found in session A, before other work depends on it. |
| The API 16 emulator behaves differently from the unit | False confidence | The unit decides; the emulator only screens for obvious failures. |
| No real Safari available | Text results for Safari are weaker | Stated in the report; rechecked when an Apple device is available. |
| A spike grows into product work | The phase overruns | Each spike has a fixed list of what it leaves out. |
| The toolchain has changed since the blueprint's checks | Wrong assumptions about Kotlin for JavaScript | Spike 0.2 starts with the current documentation. |
| Screenshots cannot be taken on the unit | The acceptance test's pixel comparison needs another source | The painter's own output as a bitmap is the substitute; a camera photo is not precise enough. Recorded for decision 0017. |

## 10. What Phase 0 does not do

- It does not write the theme format, the engine, the launcher or the Studio.
- It does not connect to, call or analyse the internals of the car's vendor services.
- It does not produce anything meant to be installed for daily use.
- It does not decide anything the measurements were meant to decide before the numbers exist.
