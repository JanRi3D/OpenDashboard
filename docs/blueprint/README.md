# OpenDashboard — project blueprint

Status: **agreed on 15 December 2026.** The project owner accepted all eight recommendations as written. The agreed decisions are recorded in [`docs/adr/`](../adr/README.md). Nothing here is implemented yet. Phase 0 is planned in [06-phase-0-plan.md](06-phase-0-plan.md) and starts on the owner's go-ahead.

This blueprint was written from scratch. No earlier OpenDashboard code, architecture or plan was read or reused. Two things were carried over because they are facts about hardware and not design decisions: the first target device is an ADAYO head unit running Android 4.2.2 at 1920 × 720, and the project skeleton in this repository sets `minSdk 16`. The project owner confirmed both (question Q1).

## How to read this

| Document | Contents | Deliverables from the brief |
|---|---|---|
| **README** (this file) | Understanding, feasibility, the reference design, where I disagree with the brief, decisions at a glance, open questions | 1, 2 |
| [01-architecture.md](01-architecture.md) | Technology evaluation and recommendation, overall architecture with diagrams, launcher, modules and plugins, data binding and actions, Studio–launcher communication | 3, 4, 5, 6, 7, 10, 15 |
| [02-theme-format.md](02-theme-format.md) | Theme engine, package specification, layout and screen sizes, example theme, example module, compatibility, validation, migration, recovery | 8, 11, 12, 13 |
| [03-studio.md](03-studio.md) | Browser editor architecture, editing model, panels, preview and simulation, how browser and car stay consistent, scope by release | 9 |
| [04-engineering.md](04-engineering.md) | Toolchain check, repository structure, performance, security and permissions, limitations, testing | 14, 16, 17, 18, 19 |
| [05-roadmap.md](05-roadmap.md) | MVP boundary, acceptance test mapping, ten phases with objective, features, tasks, dependencies, deliverables, acceptance criteria, complexity and risks | 20 |
| [06-phase-0-plan.md](06-phase-0-plan.md) | Detailed plan for Phase 0: the five spikes, budgets, what needs the head unit, order of work | Added after agreement |
| [Decision records](../adr/README.md) | The seventeen agreed decisions in short, binding form | Added after agreement |

## 1. Understanding of the project

OpenDashboard is three things that share one format:

1. **A launcher** for Android head units: the home screen of the car's display, which must start fast, work offline, survive ignition cycles and never leave the driver without a way to the apps and settings.
2. **A theme engine** that turns a declarative description into that home screen. The description covers layout, navigation, appearance, motion, which data is shown and what happens on touch. The default interface is itself such a description. A designer can replace all of it without touching the app.
3. **A browser-based Studio** in which that description is created by dragging and styling, previewed with simulated data at any resolution, and exported as a package the launcher imports.

Two boundaries keep the system maintainable:

- **Themes are data.** They contain no code and cannot do anything outside a fixed vocabulary of drawing, data keys and actions.
- **Vehicle knowledge lives outside the launcher.** Providers, built in or installed as separate apps, supply data and execute commands. The launcher is complete without any of them and shows "not available" where a car offers nothing.

The measure of success is the 15-step round trip in the brief: the same theme, edited in the browser, looking and behaving the same in the car, with safe recovery.

## 2. The reference design

I read all ten boards of the reference canvas, including their interaction logic.

| Board | What it shows | What it demands from the engine |
|---|---|---|
| Home | Clock and date top left; warning pill top centre, only when there is a warning; outside temperature and connectivity top right; five readings bottom left (gear, speed, range, fuel, cabin) each with value, unit, thin level bar and caption; six round shortcuts bottom right | Text styles with tight tracking and fixed-width digits, conditional visibility, threshold colours, progress bars, a grid, slots |
| Bottom navigation, shared by all screens | Home, temperature with arrows, four chosen apps plus "all apps", now playing with controls, fan level with arrows; seat panels that open upward | A persistent shell, app slots filled from the profile, media data and controls, a UI state variable, vehicle commands, enter and exit motion |
| Apps | Search field, grid of round app icons, a mode to choose the four navigation apps | Text input, lists from data, scrolling, writing to the profile |
| Climate | Large temperature, fan bars, air outlet choice, toggles, seat levels | Commands with values, repeated elements, selected states |
| Vehicle | Three tabs: status lists for doors, windows, tyres and warning groups; driver assistance; comfort | Tabs by state variable, status colours, an explicit "No reading" state |
| Parking | Sensor arcs around a car outline coloured by distance, cross-traffic arrows | Path shapes whose colours follow conditions |
| Signals | Browser for 390 raw vehicle signals with groups, search and "show on Home" | Provider-specific data keys, long lists |
| Edit Home | Five named places and a list of modules to put in them; unavailable modules marked "Not on this car" | Slots and a slot editor |
| Settings | Categories with toggle, choice, link, info and action rows | A system screen in theme colours |
| Theme | Live preview, six palettes, four accents | Palettes and user options as token sets |

Design vocabulary extracted from it: eleven colour tokens (ground, ink, dim, line, edge, surface, accent, on-accent, warn, crit, info); the Outfit typeface in weights 200 to 500; sizes from 16 to 160; 1-pixel borders; fully rounded controls of 56 to 92 units; motion of 160 to 400 ms on one easing curve with a reduced-motion variant; a content area of 608 units above a 112-unit navigation bar.

Three observations that shaped the architecture:

- Every screen is built from very few kinds of element: text, thin lines, circles and rounded rectangles, stroke icons, simple paths. A small set of primitives is enough to reproduce it, which is good news for rendering the same thing in two places.
- The design assumes one specific car's signal service. In this architecture that service is a provider; the Signals screen is its companion.
- The design already distinguishes two kinds of screen: those a designer would want to reshape (Home, the navigation bar, Climate, Vehicle, Parking) and those that are tools (Settings, Theme, Edit Home). The architecture makes the same cut.

## 3. Feasibility

**It is feasible. It is also four products**, and the honest risk is scope, not technology.

| Area | Assessment |
|---|---|
| Launcher on old and new Android | Feasible. Verified during planning that today's build tools still produce a Kotlin app that runs on Android 4.1, provided no current AndroidX library is used ([details](04-engineering.md#11-toolchain-check)). |
| Declarative theme format with real creative range | Feasible. The reference design needs few primitives. The format's danger is growth: every feature is permanent and must work in two renderers. |
| Same result in browser and car | Feasible to a defined tolerance, not pixel-identical. Achieved by sharing the engine and comparing both painters automatically. Text is the hard part and is measured first. |
| Studio | Feasible, and the largest single piece of work. A usable first version is realistic only with a firmly limited scope. |
| Vehicle data | Feasible per car, never in general. There is no standard on aftermarket units. Each car needs an integration, often against undocumented vendor software. |
| Running well on a 2013-class head unit | Plausible but unproven. A custom renderer that redraws only what changed is the lightest possible approach; real numbers come from the device in Phase 0. |
| Community extensibility | Good for themes and modules (data, safe to share) and for integrations (separate apps). Deliberately closed for code running inside the launcher. |

Size of the MVP: roughly 14 to 28 weeks of focused full-time work for one experienced developer with AI assistance, less in elapsed time if launcher and Studio proceed in parallel. This is a planning figure with low confidence, to be re-estimated after Phase 0.

## 4. Where I disagree with the brief, or narrow it

The brief asks to be challenged. These are the points where I recommend something different from a literal reading.

| Brief | Recommendation | Why |
|---|---|---|
| "Practically everything should be modular and customizable." | Everything a designer would reshape is. Settings, theme management, pickers, permission prompts and the rescue path have a fixed structure and only take the theme's colours and fonts. | "A broken theme must never make the launcher unusable" and "everything is themeable" cannot both hold. |
| "Third-party developers could create additional modules." | Three levels: modules as data (no code), data providers as separate apps, and, only later, externally drawn modules in their own process. No third-party code inside the launcher. | Security on devices that never get patches, start-up time, and the Studio preview staying truthful. |
| "A combination of Figma and a drag-and-drop website builder." | Yes as a direction. The first Studio is deliberately a small subset, defined in a scope table. | Editors of this kind absorb unlimited effort. |
| Editing on the head unit | Slot swapping, app assignment, palette, accent and units. Free-form design only in the Studio. | A car is a poor place for precise layout work, and the reference design's own Edit screen already works this way. |
| "Different screen sizes and aspect ratios" | The format supports them through constraints, screen classes and per-class overrides, with uniform scaling. A theme still has to be *designed* for each class. | Free-form layout cannot adapt itself to a very different shape. |
| "Verify that the result matches the browser preview." | "Matches" = identical computed geometry and screenshots within a measured tolerance. | Two different graphics stacks do not produce identical pixels. |
| "Map display where supported" | Not in the first releases. Later an Android app-widget host and an own map view on Android 5+. | An ordinary app cannot embed another app's map. |
| Quick settings | On current Android these open system panels instead of switching directly. | Android removed direct Wi-Fi and Bluetooth switching for apps. |
| Vehicle commands (climate and similar) | Read-only vehicle data first; commands as a separately approved step. | Safety and liability. |
| "The default theme must be reproducible in the visual editor." | Agreed and enforced by construction: it is an ordinary package. It is written by hand first, because the Studio does not exist yet, and re-saved by the Studio once the round trip works. | Order of construction. |
| Community gallery, sync, marketplace | Designed for, built late, and without servers of our own at first: a static index in a git repository. | Running services is a standing cost a young project should avoid. |

## 5. Decisions at a glance

All fourteen were agreed on 15 December 2026. Each has a [decision record](../adr/README.md) with the same number (D1 is record 0001, and so on). D3 and D9 are still to be confirmed by their Phase 0 spikes.

| # | Decision | Where argued |
|---|---|---|
| D1 | Support Android from API 16. Features old Android cannot offer are capabilities that degrade visibly. | [01 §1.1–1.2](01-architecture.md#11-the-constraint-that-decides-most-of-it) |
| D2 | The launcher draws themes with its own retained scene renderer on `android.graphics.Canvas` in plain Views. No Compose, Flutter or WebView. | [01 §1.2](01-architecture.md#12-android-renderer) |
| D3 | One shared engine in Kotlin Multiplatform (JVM + JS) produces a display list; Android and the browser each add a thin painter. Confirmed or replaced after a Phase 0 spike. | [01 §1.4](01-architecture.md#14-shared-rendering-logic-or-two-implementations-of-one-specification) |
| D4 | Studio: TypeScript, framework-free `studio-core`, React shell, Canvas 2D painter, static and local-first. | [01 §1.3](01-architecture.md#13-studio-canvas), [03](03-studio.md) |
| D5 | Themes are versioned JSON documents plus assets in a ZIP container, `.odtheme`. No executable content; a small expression language without loops or side effects. | [02 §1–4](02-theme-format.md) |
| D6 | Modules are declarative components. Data and commands come from providers, built in or as separate apps over AIDL. No third-party code in the launcher process. | [01 §4](01-architecture.md#4-module-and-plugin-architecture) |
| D7 | System screens have a fixed structure and take only tokens from the theme. | [01 §3.5](01-architecture.md#35-system-screens) |
| D8 | Layout by constraint boxes, row/column/grid containers, screen classes with overrides, one uniform scale factor. | [02 §6](02-theme-format.md#6-layout-and-display-compatibility) |
| D9 | The engine lays out text itself from the font file's glyph widths and pair kerning; fonts are always bundled. Confirmed in Phase 0. | [02 §7.4](02-theme-format.md#74-text) |
| D10 | Installed themes are immutable. Personal changes are an overlay in the profile, addressed by stable node ids. | [02 §9.3](02-theme-format.md#93-updates-and-personal-changes) |
| D11 | Short data keys such as `vehicle.speed`; each vehicle key is defined against the open Vehicle Signal Specification. Every value carries a status. | [01 §5](01-architecture.md#5-data-binding-and-actions) |
| D12 | Studio and launcher exchange files first. Later the launcher serves the Studio on the local network with a live link. | [01 §6](01-architecture.md#6-communication-between-studio-and-launcher) |
| D13 | Licence: Apache-2.0 for everything in this repository (see Q6). | [Record 0013](../adr/0013-licence-apache-2.md) |
| D14 | One repository for format, engine, launcher and Studio; car-specific integrations in their own repositories. | [04 §1.2](04-engineering.md#12-proposed-structure) |

## Questions and answers

The project owner answered all eight questions on 15 December 2026 with "accept all", so each recommendation stands as written.

| # | Question | Answer | Record |
|---|---|---|---|
| Q1 | Is the Android 4.2.2 head unit still the target, with the floor at API 16? | Yes | [0001](../adr/0001-minimum-android-api-16.md) |
| Q2 | Kotlin Multiplatform for the engine, decided by a Phase 0 spike, with two engines behind one test suite as the fallback? | Yes | [0003](../adr/0003-shared-engine-kotlin-multiplatform.md) |
| Q3 | Extensions only as declarative modules and provider apps, with externally drawn modules as a later, separate investigation? | Yes | [0006](../adr/0006-extension-model.md) |
| Q4 | Settings, theme management, slot editor, pickers and rescue path cannot be restructured by themes? | Yes. The Apps page stays themeable, with a built-in fallback. | [0007](../adr/0007-fixed-system-screens.md) |
| Q5 | Real vehicle data in Phase 6, after the MVP; clearly marked demo data until then? | Yes. A read-only exploration of the car's signal service alongside Phase 2 remains an option at the owner's discretion. | [0016](../adr/0016-vehicle-data-after-mvp.md) |
| Q6 | Apache-2.0 or a copyleft licence? | Apache-2.0 for everything in this repository. | [0013](../adr/0013-licence-apache-2.md) |
| Q7 | Keep the application id `me.ri3d.dashboard` or choose a new one? | A new, project-neutral id. | [0015](../adr/0015-application-identity.md) |
| Q8 | Acceptance on the head unit plus one current Android device, with "matches" meaning identical computed geometry plus screenshots within a tolerance measured in Phase 0? | Yes | [0017](../adr/0017-mvp-acceptance.md) |

### Still open

These do not block Phase 0, but each needs an answer from the project owner.

| Item | Needed by | Detail |
|---|---|---|
| Exact application id | First build given to anyone else, at the latest Phase 2 | `org.opendashboard.launcher` if the project controls the `opendashboard.org` domain, otherwise `me.ri3d.opendashboard`. |
| How the head unit is reached | The first head-unit session of Phase 0 | Whether the unit is in the car or on a bench, and whether `adb` works over USB or the network. See [06-phase-0-plan.md, section 4](06-phase-0-plan.md#4-what-is-needed-from-the-project-owner). |
| Browsers for the text spike | Spike 0.3 | Whether an Apple device is available for a real Safari run. Without one, Safari is covered only by a substitute build. |

## Next step

Phase 0, as planned in [06-phase-0-plan.md](06-phase-0-plan.md). It is the first phase that writes code, and all of its spike code is disposable measurement code. It starts when the project owner gives the go-ahead and agrees the budgets in that plan.
