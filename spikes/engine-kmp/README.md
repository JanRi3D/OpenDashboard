# Spikes 0.2 and 0.3: shared engine, and text

Disposable measurement code for [Phase 0](../../docs/blueprint/06-phase-0-plan.md). The numbers are in [`docs/reports/phase-0.md`](../../docs/reports/phase-0.md).

Spike 0.3 (text) lives here rather than in a folder of its own because it needs the miniature engine's font reader.

| Folder | What it is |
|---|---|
| `engine/` | The miniature engine, Kotlin Multiplatform (JVM and JavaScript). Spike 0.2: theme reading, layout, display list. Spike 0.3: `Sfnt.kt` (font-table reader), `TextCard.kt`. Spike 0.4: `SceneGen.kt` writes the scene for `../render-android`. |
| `fixtures/` | Test themes F20, F500, F2000 and the text card the engine wrote (`textcard.json`). |
| `fonts/` | Outfit (three weights) and Source Sans 3, both under the SIL Open Font License. `MetricsProbe*.ttf` are generated test fonts, see `tools/make_metrics_probe.py`. |
| `android/` | Spike 0.2 on Android: runs the engine timing at start and writes `engine-bench.txt`. |
| `textcard/` | Spike 0.3 on Android: draws the text card four ways, saves pictures, shows the card on screen. |
| `web/` | Spike 0.2 and 0.3 in the browser: TypeScript wrapper, canvas painters, measuring pages, Playwright runners. |
| `tools/` | Text analysis (Python with numpy, Pillow, fontTools) and the Android capture script. |

## Running it

From the repository root, in Git Bash. `ANDROID_HOME` must point to the Android SDK.

```
# Engine tests on both targets, and the desktop measurements
./gradlew -p spikes/engine-kmp :engine:jvmTest :engine:jsTest
./gradlew -p spikes/engine-kmp :engine:bench

# Browser side. The second Gradle task refreshes the folder the web code imports from; do not skip it.
./gradlew -p spikes/engine-kmp :engine:jsNodeProductionLibraryDistribution
cd spikes/engine-kmp/web && npm install && node build.mjs
PLAYWRIGHT_BROWSERS_PATH=0 npx playwright install firefox webkit
PLAYWRIGHT_BROWSERS_PATH=0 node run-browsers.mjs full        # spike 0.2
PLAYWRIGHT_BROWSERS_PATH=0 node run-text.mjs                 # spike 0.3

# Android side
./gradlew -p spikes/engine-kmp :android:assembleRelease :textcard:assembleRelease
bash spikes/engine-kmp/tools/text-android.sh <adb serial> <result name> <host|screencap>

# Text: regenerate the card, check the font reader, analyse the pictures
./gradlew -p spikes/engine-kmp :engine:bench -PbenchMode=textcard
python spikes/engine-kmp/tools/text_check_reader.py
python spikes/engine-kmp/tools/text_analyze.py
```

Results land in `web/results/`. The per-platform pictures of the text card are not kept in version control (about 7 MB); the analysis (`web/results/text/analysis.txt`) and each platform's own figures are.

## The four ways of drawing text that spike 0.3 compares

| | Positions decided by | Drawn by |
|---|---|---|
| A | The platform | The platform, whole texts |
| B | The engine | The platform, one character at a time, at exact positions |
| S | The engine, rounded to whole device pixels | The platform, one character at a time |
| C | The engine | The platform's path filling, from outlines the engine read from the font file |
