# Spike 0.4: rendering on the head unit

Disposable measurement code for [Phase 0](../../docs/blueprint/06-phase-0-plan.md). The numbers go into [`docs/reports/phase-0.md`](../../docs/reports/phase-0.md).

**Question.** Does drawing a display list through one View per layer meet the frame and start-up budgets on the head unit?

The app draws a scene of about 200 nodes (60 texts, 101 rectangles and lines, 41 icons) that was laid out in advance, so it measures drawing and nothing else. One button runs every experiment (E1 to E7 of the plan) and appends the results to `render-results.txt` in the app's folder and in `OpenDashboard-probe` on every writable storage. See [SESSION-B.md](SESSION-B.md) for how it is used at the unit.

```
./gradlew -p spikes/render-android assembleRelease
adb shell am start -n org.opendashboard.spike.render/.RenderActivity --ez auto true [--ez quick true]
```

`src/main/assets/scene.json` is generated: `./gradlew -p spikes/engine-kmp :engine:bench -PbenchMode=scene`. The fonts next to it are copies of Outfit (SIL Open Font License, see `OFL-Outfit.txt`).

`results/` holds runs on the two emulators. They show that the app works; they say nothing about the head unit's speed.
