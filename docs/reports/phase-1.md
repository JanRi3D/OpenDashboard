# Phase 1 progress: the engine core

> This report describes the engine as of commit `da39f22` and is kept as written. Most of what it calls missing has been built since: see the [alpha report](alpha.md).

State: 15 December 2026. Plan: [roadmap, Phase 1](../blueprint/05-roadmap.md#phase-1--theme-format-v1-and-a-vertical-slice).

**Phase 1 was started early and only in part.** The roadmap says that no phase is built on an assumption an earlier phase was meant to measure, and Phase 0 is not finished: both head-unit sessions are open ([Phase 0 report](phase-0.md), section 2). On 15 December 2026 the project owner asked to go on building. Work therefore began with the parts of the engine that no result from the head unit can change, and stopped short of everything that such a result decides.

Nothing described here has run on Android or in a browser yet. Section 3 lists what is not verified.

## 1. What exists

| Part | Where | Tests |
|---|---|---|
| Engine module in the main build: Kotlin Multiplatform for the JVM (Java 11 bytecode) and JavaScript (ES2015). The build downloads neither Node nor Yarn | `engine/`, `build.gradle.kts`, `gradle.properties` | |
| JSON reader that keeps the position of every value, so a fault in a theme is reported with file, line and column. Strict: no comments, no duplicate names, no trailing commas | `engine/…/model/` | 10 |
| Expressions: reader, evaluator, the fixed functions, format styles, texts with `{{ }}`, and a check of kinds when a theme is loaded | `engine/…/expr/` | 18 |
| Own writing of numbers, times and dates, and an own table for capital and small letters | `engine/…/text/`, `engine/…/expr/Formats.kt` | 6, and 2 on the JVM only |
| Font reader: character map, widths, line metrics, pair kerning from `GPOS` or the older `kern` table ([decision record 0018](../adr/0018-pair-kerning-from-format-version-1.md)) | `engine/…/layout/FontFile.kt` | 10 |
| Text layout: widths with kerning and tracking, fixed-width digits, line breaks, cutting with an ellipsis | `engine/…/layout/TextLayout.kt` | 19 |
| Theme reader: manifest, tokens, palettes, options, fonts, screen classes, state, components, shell and pages | `engine/…/theme/` | 7 |
| Scene compiler and validator: turns the documents into nodes, fills in components, checks every page on every screen class and every component on its own | `engine/…/scene/SceneCompiler.kt`, `ThemeValidator.kt` | 14 |
| Box layout: free, row, column, grid, percentages, hugging, growing, aspect | `engine/…/scene/BoxLayout.kt` | 11 |
| Display list with layers, data store, interface state, rules, hit testing, tap actions | `engine/…/scene/` | 8, 11 with the example theme, 2 across platforms |
| The blueprint's example theme, reduced to the implemented node types, with four reference frames | `spec/fixtures/themes/minimal-black/` | |
| Test fonts, the kerning values the engine must find, and the script that produces both | `spec/fixtures/fonts/`, `tools/fixtures/` | |
| Specification chapters for what was built | [documents](../../spec/format/documents.md), [layout](../../spec/format/layout.md), [display list](../../spec/format/display-list.md), [expressions](../../spec/format/expressions.md), [text](../../spec/format/text.md) | |
| A workflow that runs the engine tests on both targets and builds the app | `.github/workflows/ci.yml` | |

## 2. Results

- **Tests:** 116 tests pass both on the JVM and in JavaScript under Node 26. Two more run only on the JVM; they compare the engine's case table with Java's own for U+0000 to U+052F. (The JVM run counts 119, because the command that rewrites the reference frames is also started as a test and normally does nothing.)
- **Same frames on both platforms:** four frames of the example theme, and 1,200 frames of 300 random themes whose data changes, give the same drawing operations to the last bit on the JVM and under Node. In the random themes a scene that followed the changes always equals one built from scratch.
- **Example theme:** it loads without a finding. The positions at 1920 × 720 were worked out by hand and match. The four reference frames were also drawn once in Chrome with a throwaway script and looked at; they show what the theme describes.
- **Damaged themes:** in 1,500 rounds random pieces of one of the theme's files were replaced. Each time the theme was refused with messages or could be shown; nothing failed. Themes that multiply nodes, texts or expressions through nested components are stopped by limits.
- **Kerning:** for all 9,025 pairs of the characters U+0020 to U+007E in five fonts, the engine finds the value that fontTools computes from the parsed tables with independent code. For the four fonts with a `GPOS` table, Chrome 158 and Edge 159 measure the same width for every one of those pairs. For the older `kern` table the engine follows the OpenType specification; Chrome treats two rarely used flags differently ([text, section 5](../../spec/format/text.md#5-pair-kerning)).
- **Damaged fonts:** 400 copies of a font with random bytes changed, and nine truncated files, are either refused or answered without a failure.
- **Clock:** with fixed-width digits, the width of the time and the position of its colon are the same for all 1,440 minutes of a day.
- **App:** `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug` still passes with the engine module in the build. The app does not use the engine yet.

## 3. Not verified

- **No run on Android, and the engine itself has not run in a browser.** The code has run on the desktop JVM and under Node only. Phase 0 ran a separate spike engine on nine runtimes, among them an Android 4.1 emulator; the new code follows the same number rules, but that is a design intention, not a measurement.
- **No timing and no allocation measurement.** Where the code says it creates no objects per frame, that follows from how it is written and has not been measured.
- **The workflow has never run.** Nothing is pushed.

## 4. Decided while building

- The rules listed at the end of each specification chapter under "Decided while building". They are not in the blueprint and are open to review. The ones with the widest effect: boxes never depend on data ([documents, section 3](../../spec/format/documents.md#3-values)), opacity is multiplied into colours ([display list, section 4](../../spec/format/display-list.md#5-decided-while-building)), and what happens when a box gives fewer than two values per axis ([layout, section 2](../../spec/format/layout.md#2-sizes)).
- Fixed-width digits are centred in the width of the widest digit. In the example theme's large clock this is visible: "12:47" starts about 24 units to the right of the line below it, and the gaps around the 1 are wide. The colon stays in place in return. Whether the default theme should use fixed-width digits for its clock is a design question for its author.
- The engine's package name is `org.opendashboard.engine`. The application id is still open ([decision record 0015](../adr/0015-application-identity.md)); the package name can follow it later at the cost of a rename.
- `spikes/` stays until the head-unit sessions are done, although Phase 1 work has begun.

## 5. What Phase 1 still needs

Not blocked by the head unit:

- Package reader (ZIP with safety checks and hashes) and migration framework.
- The node types icon, image, gauge, repeat, scroll and input, arcs and paths, transforms, shadows, transitions and animations.
- Checks of action arguments and of touch target sizes.
- JSON Schema, about thirty conformance fixtures, the command-line tool to validate and pack.
- Data simulator with three scenarios.
- Canvas 2D painter and preview page, except for how text is drawn.
- The default theme's Home page and shell for the `ultrawide` class.
- The engine as an npm package.

Waiting for the head unit:

- How text is drawn (Phase 0 report, section 5.7), and with it whether the engine needs glyph outlines.
- The Android painter's layer strategy and the test activity's frame budget (session B).
- Whether the launcher can be the home app on this unit at all (session A).
- The phase's acceptance: the Home page on the head unit, on a current Android device and in the browser.
