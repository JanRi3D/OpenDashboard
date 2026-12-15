# Phase 0 report (interim)

State: 15 December 2026. Plan: [Phase 0 plan](../blueprint/06-phase-0-plan.md).

**Everything that can be measured without the head unit is measured. Nothing has been measured on the head unit yet.** Both head-unit sessions are prepared: the apps are built, tested on emulators and described step by step. Until those sessions have happened, no budget that names the head unit can be called met, and emulator timings are not a substitute.

The work described here was committed on 15 December 2026 on the branch `v2-rework`. On the same day the project owner asked to go on building before the head-unit sessions; what was started, and what was deliberately left alone, is in the [Phase 1 progress report](phase-1.md). One decision followed from these results on the same day: pair kerning is part of the engine from format version 1 ([record 0018](../adr/0018-pair-kerning-from-format-version-1.md)). The other decision records are unchanged; section 9 lists the changes I propose.

## 1. Budgets at a glance

| Spike | Budget | Desktop, browsers, emulators | Head unit |
|---|---|---|---|
| 0.1 | Shrunk release probe runs on Android 4.1 with no class rejected | **Pass.** 15 of 15 checks on the Android 4.1 emulator and the Android 17 emulator | Open, session A |
| 0.1 | One dex file | **Pass.** One | |
| 0.1 | At most 32,768 method references | **Pass.** 2,652 | |
| 0.2 | Engine bundle at most 600 KB gzip | **Pass.** 20.4 KB (25.3 KB with the font reader from 0.3) | |
| 0.2 | 500 nodes laid out and emitted in at most 4 ms, desktop browser, median | **Pass.** 0.030 to 0.058 ms in four browsers | |
| 0.2 | The same in at most 16 ms on the head unit | Not valid (emulator: 0.37 ms) | Open, session B |
| 0.2 | Identical display-list bytes on every runtime | **Pass** on nine runtimes | Open, session B |
| 0.3 | Glyph positions within 0.5 device pixels between platforms | Depends on how text is drawn, see section 5: two ways fail, two pass | Open, session B |
| 0.3 | Running clock: no digit changes width | **Pass** with fixed-width digits: 0 of 1,440 minutes differ | |
| 0.3 | Thin weights acceptable on the panel | | Open, your judgement in session B |
| 0.4 | Redraw of one layer, 95th percentile at most 16 ms | App ready; emulator figures not valid | Open, session B |
| 0.4 | Process start to first frame at most 1.5 s | App ready | Open, session B |
| 0.5 | Findings only | Probe ready and tested on emulators | Open, session A |

## 2. What is waiting for you

1. **Session A at the head unit.** Kit: `spikes/headunit-probe/dist/session-a/` with [guide](../../spikes/headunit-probe/SESSION-A.md). It decides the launcher's basic premise on this unit: whether the firmware accepts a third-party home app.
2. **Session B at the head unit.** Kit: `spikes/render-android/dist/session-b/` with [guide](../../spikes/render-android/SESSION-B.md). It can follow A directly if you have the time; nothing in B depends on fixes from A.
3. **A choice for text**, after you have seen the variants on the panel (section 5.7).
4. Still open from the plan: the exact application id, and whether a current Android device and an Apple device are at hand.

## 3. Spike 0.1: toolchain on old Android

**Question.** Does what our toolchain produces run on Android 4.1?

Toolchain: Android Gradle plugin 9.3.3, Gradle 9.5.0, Kotlin 2.4.21, compile SDK 36.1, minimum SDK 16. The probe uses the Kotlin standard library, coroutines (dispatchers, channels, flows) and three JSON readers.

| Check | Android 4.1.2 emulator (Dalvik) | Android 17 emulator (ART) |
|---|---|---|
| Checks passed | 15 of 15 | 15 of 15 |
| Dex files, method references (release) | 1 file, 2,652 references, 300 KB | same file |
| APK size (release) | 163,662 bytes | |
| JSON, 87 KB theme-like file, median: kotlinx.serialization, tree | 6.3 ms | 2.2 ms |
| kotlinx.serialization, typed classes | 20.0 ms | 2.0 ms |
| Hand-written reader | 8.1 ms | 1.0 ms |
| Android's own `org.json` | 9.3 ms | 0.8 ms |

Findings:

- **A class that catches an exception type missing on old Android** is rejected by Dalvik's verifier in the debug build and accepted in the shrunk release build. The two builds behave differently, so old-Android testing must always include the release build, and code that touches newer APIs goes into a separate holder class. The probe confirms that a holder class is never loaded below its API level.
- The unshrunk debug build has 21,641 method references in one 4.9 MB dex file: a third of the single-file limit before any product code. Shrinking is not optional on this platform.
- A hand-written JSON reader is as fast as the library's tree reader on Dalvik and reports error positions. Section 4 shows it is also far smaller in the browser bundle.

## 4. Spike 0.2: shared engine

**Question.** Can one Kotlin Multiplatform engine serve Android and the browser?

Built: a miniature engine (theme reading, token resolution, layout with rows, columns, free placement, grow, gap, padding, alignment; display list per layer; value updates), a TypeScript wrapper with four calls, canvas painters for Android and the browser, and measuring harnesses. Three test themes: F20 (hand-written), F500 (500 nodes, 100 texts, 7 layers in the display list), F2000.

### 4.1 Identical results

The display lists of nine conformance steps (three viewports, three data sets) are hashed with SHA-256. All of the following give the same three hashes:

desktop JVM 21 · Node.js 26 · Chrome 158 · Edge 159 · Firefox 162 · WebKit 27.2 (a substitute build, not Safari on an Apple system) · Android 4.1.2 emulator, release and debug · Android 17 emulator.

The number rule that made this work without effort: 64-bit floating point only; add, subtract, multiply, divide, minimum, maximum, floor; every emitted length an integer in sixty-fourths of a design unit; the engine's own decimal formatting. The engine's tests (8, with a fixed expected fingerprint) pass on the JVM and in JavaScript.

### 4.2 Size

| What | Raw | gzip | brotli |
|---|---|---|---|
| Engine alone, minified | 58,878 B | 20,398 B | 17,931 B |
| Engine with the font reader and text card of spike 0.3 | 71,949 B | 25,308 B | 22,296 B |
| The same engine reading JSON with kotlinx.serialization | 217,800 B | 68,159 B | 56,768 B |

The budget is 600 KB gzip. The JSON library alone would be twice the size of the whole miniature engine; parsing speed is the same (0.62 ms hand-written, 0.55 ms library, for F500 in Chrome).

### 4.3 Speed

Layout and emission of F500, median (95th percentile):

| Runtime | Full pass | Value change, same width | Value change, new width |
|---|---|---|---|
| Desktop JVM | 0.015 ms (0.028) | 0.002 ms | 0.015 ms |
| Chrome | 0.038 ms (0.045) | 0.006 ms | 0.040 ms |
| Edge | 0.038 ms (0.045) | 0.006 ms | 0.043 ms |
| Firefox | 0.058 ms (0.08) | 0.009 ms | 0.077 ms |
| WebKit | 0.030 ms (0.04) | 0.005 ms | 0.034 ms |
| Android 4.1 emulator, release | 0.37 ms (10.8) | 0.053 ms | 0.395 ms |
| Android 17 emulator | 0.023 ms (0.085) | 0.004 ms | 0.024 ms |

F2000: 0.10 ms on the JVM, 0.21 to 0.28 ms in browsers, 1.5 ms on the Android 4.1 emulator, 0.18 ms on the Android 17 emulator. The high 95th percentile on the Android 4.1 emulator is garbage collection, see 4.4.

A value change that keeps its text's width re-emits one layer and runs no layout. One that changes the width runs one layout and re-emits all layers; that is the miniature's simplification, not a property of the design.

Other figures: reading and building F500 takes 0.39 ms on the JVM, 0.85 to 1.27 ms in browsers and about 7 ms on the Android 4.1 emulator. Loading the engine module in a browser takes 4 to 8 ms, and theme text to first display list 2.5 to 4.3 ms. Handing a display list of 5,000 operations to JavaScript as a typed array costs 0.012 to 0.014 ms; as JSON text 0.5 to 1.1 ms. Rebuilding the JavaScript bundle after a one-line change takes about 2 seconds.

### 4.4 Findings

- **64-bit integers are 45 to 80 times slower than floating point in the JavaScript build** (58 to 131 ms against 1.3 to 1.8 ms for the same work). The engine must not use them in anything that runs per frame. On the Android 4.1 emulator the same test runs the other way round (1.5 ms with integers, 10.6 ms with floating point). That does not change the rule, because identical results in the browser need floating point, and the complete layout pass still takes 0.37 ms there; it is a reason to watch arithmetic-heavy code on the head unit.
- **Dalvik's garbage collector pauses for 10 to 12 ms** on the emulator. Those pauses are the outliers in every Android 4.1 measurement. The engine's per-frame path should reuse its buffers and allocate nothing.
- The generated TypeScript typings are usable; two warts (properties that are read-only in Kotlin appear writable, and internal metadata is exported) are hidden by the hand-written wrapper.
- An Android app consumes the multiplatform module's JVM half as an ordinary dependency. Release APK of the timing app, engine included: 92,820 bytes.

**Verdict so far.** The Kotlin Multiplatform engine clears every gate that does not need the head unit, with margins of a factor of 25 and more. The remaining gate is the timing on the head unit.

## 5. Spike 0.3: text

**Question.** Which way of placing and drawing text gives the same result on Android 4.x, current Android and browsers?

![The text test card](phase-0/text-card.png)

### 5.1 What was built

A font-table reader in the engine: character map, advances, three sets of vertical metrics, TrueType outlines including composite glyphs, and the font's substitution table for fixed-width digits. Checked against an independent font library: 48 glyphs, no mismatch in advance, box, outline or glyph choice. The reader writes the same test card, byte for byte, on the JVM, in three browser engines and on both Android emulators.

Test fonts: Outfit in three weights (TrueType outlines) and Source Sans 3 (the other outline format), both under the SIL Open Font License. Outfit's normal digits have different widths (the 1 is half as wide as the 0), and it has separate fixed-width digit glyphs that only a font feature reaches.

Four ways of drawing were compared. The plan named three; S was added when B failed.

| | Positions decided by | Drawn by |
|---|---|---|
| A | The platform | The platform, whole texts |
| B | The engine | The platform, one character at a time, at exact positions |
| S | The engine, rounded to whole device pixels | The platform, one character at a time |
| C | The engine | The platform's path filling, from outlines the engine read from the font file |

Platforms: Chrome 158, Firefox 162, WebKit 27.2 (substitute build), Android 4.1.2 emulator, Android 17 emulator. On Android each variant was captured twice: drawn into a bitmap (software), and drawn to the screen through the normal hardware path. **Both emulators run their graphics chip in software, so "screen" shows what Android's hardware drawing code does, not what a real chip does.**

### 5.2 How positions were measured

For each glyph the analysis draws the outline itself, with exact coverage, at the position the engine intended, and finds the shift at which that drawing fits the platform's picture best. A deliberately moved text confirms the method: on every platform a 1 px move was measured as 0.96 to 1.00 px, and unmoved text as 0.000.

The plan's first idea, and my first implementation, compared centres of brightness. That measures each drawing library's edge treatment as well as the position: Chrome on Windows strengthens thin strokes, which moves the centre of brightness of a "2" by 0.6 px without moving the glyph. I replaced the method rather than report those numbers.

### 5.3 Result: the budget

Largest distance of the same glyph between any two platforms, over all styles and the three scales (0.8, 1.0, 1.5):

| | Horizontal | Vertical | Budget of 0.5 px |
|---|---|---|---|
| A | texts end up to 17 px apart | | **Fails** by a wide margin |
| B | 0.72 px | 1.30 px | **Fails** (11 of 12 style and scale combinations) |
| S | 0.22 px | 0.34 px | **Passes** (12 of 12) |
| C, all platforms that smooth edges | 0.19 px | 0.18 px | **Passes** (12 of 12) |
| C, including the Android 17 emulator's screen | 0.62 px | 0.70 px | Fails there, see 5.5 |

Why each fails or passes:

- **A.** Current Android and browsers apply the font's kerning and letter spacing; Android 4.1 has neither. The clock at 128 units ends 17 px further right on Android 4.1. Fixed-width digits are not available to A on old Android at all.
- **B.** Android 4.1's hardware drawing ignores fractional glyph positions and puts every glyph on a whole pixel, while the other platforms honour the fraction. Vertically, platforms disagree on what to do with a baseline that falls between pixels, which shows at scale 0.8.
- **S.** Once the engine rounds, every platform is asked for the same whole-pixel position and they agree. The price is that each glyph sits up to half a pixel from its ideal place, identically everywhere.
- **C.** The outline is the same and the position is exact; what remains is the difference between path fillers.

### 5.4 Result: pixels and weight

Share of text pixels whose brightness differs by more than 64 of 255 between two platforms, at scale 1.0:

| Pair | S | C |
|---|---|---|
| Android 17 bitmap and WebKit | 0.12 % | 0.00 % (identical pictures) |
| Android 17 bitmap and Firefox | 0.00 % | 0.00 % |
| Android 4.1 bitmap and Android 17 bitmap | 0.01 % | 0.01 % |
| Chrome and Firefox | 5.6 % | 0.43 % |
| Chrome and Android 4.1 bitmap | 5.4 % | 0.47 % |
| Chrome and WebKit | 15.9 % | 0.42 % |
| Android 4.1 screen and Chrome | 16.3 % | 2.6 % |

How heavy the thin clock digits come out, as drawn brightness divided by true outline area (1.00 is exact):

| | Android 4.1 | Android 17 | Chrome | Firefox | WebKit |
|---|---|---|---|---|---|
| S and B | 1.00 to 1.03 | 1.01 to 1.04 | 1.07 to 1.09 at scales 0.8 and 1.0, 1.01 at 1.5 | 1.02 to 1.05 | 1.00 |
| C | 0.99 | 0.98 to 1.01 | 0.99 | 0.99 | 0.99 |

With S, thin text in the Studio (Chrome) looks slightly bolder than on the device. With C it has the same weight everywhere.

![The clock on every platform, enlarged twice](phase-0/text-clock-comparison.png)

### 5.5 Two things C showed

- **On the Android 17 emulator, outlines drawn straight to the screen have no edge smoothing at all** (the picture contains only black and white). Drawn into a bitmap, or to the screen through a software layer, the same outlines are smooth and exact (0.06 px horizontally, 0.10 px vertically). This may be a property of the emulator's software graphics chip. It has to be checked on a real current device before C is relied on for direct drawing, and it shows that C's quality on the hardware path depends on the graphics driver.
- **On Android 4.1, outlines drawn straight to the screen are slightly soft.** The old drawing library turns each outline into a small picture and places that picture between pixels. Placing outlines on whole pixels, or drawing text layers in software, avoids it. Spike 0.4 measures both.

### 5.6 The other questions the plan asked

| Question | Answer |
|---|---|
| Fixed-width digits | Both ways work and neither jitters: 0 of 1,440 clock texts differ in any cell position; with normal digits 1,439 differ. Centring the normal digit in a cell is available to every variant. The font's own fixed-width glyphs are only reachable with C, because Android draws by glyph number only from version 12. |
| Whole pixels or fractions | Whole pixels for S (it is what makes S pass). C can keep fractions in software; on Android 4.x hardware drawing, whole pixels are sharper. |
| Both outline formats on Android 4.x | The Android 4.1 emulator loads and draws the Source Sans 3 OTF with the file's own glyphs (measured width 2,834.9 against 2,835 from the file). The head unit has to confirm. For C the engine's reader handles TrueType outlines only so far. |
| Which vertical metrics define line height | A probe font with three different sets shows that the platforms disagree: Android 4.1 always uses the `hhea` set; Android 17 uses `hhea`, or the typographic set when the font asks for it; browsers on Windows use the Windows set, or the typographic set when the font asks for it. So the engine must take line height from the file itself. Proposal: the `hhea` set, or the typographic set when the font's flag asks for it. |
| Chinese and Arabic (recorded only) | The theme font has none of these characters (6 of 6 and 16 of 16 missing). Handed a whole text, every platform substitutes a system font, and the results differ: the Arabic line is 233 px wide in Chrome and Firefox, 268 px on Android 17, 309 px in WebKit and 312 px on Android 4.1. Such text can only be drawn the platform's way, outside the matching guarantee. Decision record 0009 already says so. |
| Cost | Drawing the card (131 glyphs, scale 1.5) into a bitmap on the Android 4.1 emulator: A 0.40 ms, S 0.42 ms, B 0.40 ms, C 1.07 ms. In browsers 0.1 to 0.3 ms for any variant in Chrome and WebKit, 1.6 to 2.2 ms in Firefox. Head-unit figures come from session B. |

### 5.7 Recommendation

Decision record 0009's core holds: the engine places text, platforms do not. A is out. B, the variant I recommended in the plan, fails and should be dropped.

Between S and C:

| | S | C |
|---|---|---|
| Position budget | Passes, 0.34 px | Passes, 0.19 px |
| Same weight in Studio and on device | No, Chrome is up to 9 % heavier on thin text | Yes |
| The font's own fixed-width digits and other alternates | No | Yes |
| Outline formats | Both, as far as the emulator shows | TrueType only, until a second reader is written |
| Small-size tuning by the platform | Kept | Lost. Not visible at 16 px and above on the emulator pictures; your eyes on the panel decide |
| Drawing cost | Lowest | About 2.5 times S in software on the emulator; on the hardware path it depends on keeping outlines between draws |
| Risk | Low | Edge smoothing on the hardware path depends on the driver |

**My recommendation is C, drawn into software layers, provided session B shows that it looks right on the panel and meets the redraw budget. S is the fallback and is known to pass.** The reasons: C makes the Studio preview and the device agree at pixel level instead of only at position level, which is what the acceptance test in decision record 0017 is about, and it is the only way to the font's own digits on Android 4.x.

This choice does not touch the theme format. The display list already carries character, glyph number and position for every glyph, which serves both; the choice is made in the painters and could even differ by text size.

### 5.8 Kerning: a decision that should not wait

**Decided on 15 December 2026: yes.** Recorded as [decision record 0018](../adr/0018-pair-kerning-from-format-version-1.md). The reasoning as it was put to the project owner:

Decision record 0009 says version 1 has no kerning and that it "can be added later without changing themes". The measurement puts a number on what is given up: with the font's kerning the clock `12:47` at 128 units is 7 px narrower, a 432 px line of body text 4 px narrower. Adding kerning later would change the width of every text in every existing theme, and with it layouts that hug their text. So it is either in the format's first version, or it needs a per-theme switch later. I recommend reading pair kerning from the font in Phase 1, applied to everything except fixed-width digits. Cost: one more table in the font reader. It is somewhat more than the substitution reader written for this spike, because it also needs glyph classes, and shares that reader's coverage tables.

## 6. Spike 0.4: rendering on the head unit

**Question.** Does drawing a display list through one View per layer meet the frame and start-up budgets on the head unit?

This spike can only be answered on the unit. What exists: the self-recording app, tested end to end on both emulators.

![The test scene](phase-0/render-scene.png)

- Scene: 60 texts, 101 rectangles and lines, 41 icons, laid out in advance by the engine and stored as a file, so the app measures drawing only. Six layers, one View each.
- One button runs E2 to E7 and then closes and restarts the app five times for E1. A full run takes under three minutes on the emulator. Results are appended to a text file in the app's folder and on the USB stick.
- Variants: window with hardware drawing and without; no layers, hardware layers, software layers, hardware layers only while moving; text as A, S, C with outlines rebuilt on every draw, and C with outlines kept.
- Also recorded: graphics chip name, largest texture, memory limits.

What the emulator run shows about the app, not about the unit:

- It runs on Android 4.1 and Android 17, release build, no rejected class.
- The measurement separates the cases as intended. Changing a value in its own small layer costs 2 to 4 ms of frame work; changing it inside the full-page layer costs 6 to 29 ms depending on how text is drawn. That difference is the reason for the layer design.
- With hardware drawing switched off for the window, every frame costs 23 ms or more whatever changed, and most animation frames are late. If the head unit turns out to have hardware drawing disabled, the budgets are in danger; the first lines of the result file will say which it is.
- Nothing is drawn and no processor time is used while nothing changes (3 ms in 60 s).
- Memory figures do not include what the graphics chip holds for hardware layers. On the unit the "other" column may or may not show it; if not, the layer memory question stays partly open.
- An app cannot restart itself from Android 10 on, so automatic cold starts only happen on older versions. That includes the head unit.

Limits of the method: frame work is the main thread's time from just before Android draws the window until it is done. On Android 4.x that includes sending the frame to the graphics chip. From Android 5 on, part of the drawing happens on another thread that the figure does not see.

## 7. Spike 0.5: head unit behaviour

Findings come from session A. The probe was tested on the Android 4.1 emulator at 1920 × 720 and on the Android 17 emulator:

- The home-role test works as designed: after enabling, Android offers the probe next to the stock launcher; with "Always", Home leads to the probe from any app; after a restart the device comes up in the probe; after disabling, the stock launcher is back.
- Media keys sent by the probe reach the music player, and the player's broadcasts are logged with keys and types only.
- The device report has 12 sections and none failed, on either emulator.

What the report leaves out is listed in the session guide: no serial numbers, no network details, and user-installed apps are counted but not named, except apps that offer themselves as home app or music player.

## 8. Task 0.6: repository

First half done: the skeleton builds with the current toolchain, minimum SDK 16; licence (Apache-2.0), readme and contribution guide are in place; `spikes/` is separate from product code and each spike builds on its own. Second half (module skeleton, continuous integration, linters) follows the head-unit sessions, as planned.

## 9. Proposed changes to decision records

None of these is applied yet. Kerning is not in this list any more: it is decided and recorded as 0018.

| Record | Proposal |
|---|---|
| 0003 Shared engine in Kotlin Multiplatform | Keep "accepted, to be confirmed". Every gate except the head-unit timing is met. Add the two rules from 4.4: no 64-bit integers and no allocation on the per-frame path. |
| 0005 Theme format | The theme reader is hand-written; no JSON library in the engine (sections 3 and 4.2). |
| 0009 Engine-owned text layout | Confirm the core. Replace "painters draw glyphs at given positions" with the outcome of 5.7 after session B. Add: line height from the font file's own metrics by the rule in 5.6; fonts with TrueType outlines only if C is chosen and until a second outline reader exists. Kerning is already settled by record 0018. |
| 0017 Acceptance | Comparison method and tolerance, from the measurements: (1) per element, the best-fit shift between the Studio's picture and the device's picture must be under 1 px; platforms differ by at most 0.34 px, and a 1 px move is detected reliably. (2) Per element, at most 2 % of its text pixels may differ by more than half the brightness range; correct renderings differ in at most 0.2 % with S or C (leaving out the unsmoothed outlines of 5.5), and a 1 px displacement changes 14 to 23 %. Whether a true screenshot can be taken on the unit is a session A question; if not, the painter's own bitmap is compared instead. |

## 10. Limits of these results

- **No head-unit number exists yet.** Emulator timings say that the code runs, not that it is fast enough.
- Both emulators draw with a software graphics chip. Everything about the hardware drawing path needs a real device: the head unit for Android 4.x, and a current phone or tablet for the missing edge smoothing found in 5.5.
- WebKit was a substitute build on Windows. It does not draw text the way Safari does on Apple systems. With C that matters less, because no platform text drawing is involved, but it is unverified.
- Text was tested with one typeface family in Latin script. Line breaking, ellipsis and right-to-left text were outside this spike.
- The text styles and the test scene imitate the density of a dashboard page. They are not the default theme, which does not exist yet.

## 11. Reproducing

Each spike folder has a readme with its commands: [`spikes/engine-kmp`](../../spikes/engine-kmp/README.md) for 0.2 and 0.3, [`spikes/render-android`](../../spikes/render-android/README.md) for 0.4. Result files are under `spikes/engine-kmp/web/results/` and `spikes/render-android/results/`; the text analysis is `spikes/engine-kmp/web/results/text/analysis.txt`.
