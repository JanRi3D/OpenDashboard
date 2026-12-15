# 0019 — Characters are drawn by the platform, one at a time, for now

- Status: Provisional. Chosen while building, to be confirmed or replaced after head-unit session B
- Date: 2026-12-15
- Completes: [0009](0009-engine-owned-text-layout.md), which leaves open how the engine's glyph positions become pixels
- Evidence: [Phase 0 report, section 5](../reports/phase-0.md)

## Context

The engine decides where every glyph goes. How it is drawn was to be decided on the head unit: Android 4.2 can draw characters itself or fill their outlines, and the two differ in sharpness, weight and speed. Session B has not taken place, but a launcher that draws no text cannot be tried out.

## Decision

- Both painters let their platform draw each character on its own, at a whole device pixel, on a baseline at a whole device pixel.
- Above 200 pixels the Android painter fills the outline instead, because Android refuses larger characters.
- The display list carries both the glyph number and the character, so that changing to outlines touches only the two painters. Themes, packages and layout stay as they are.

## Alternatives considered

- **Fill outlines everywhere:** equal shapes in the car and in the browser. Small text loses the platform's fine tuning, and the cost on the head unit is unknown.
- **Wait for session B:** nothing could have been shown on any screen until then.

## Consequences

- Letter spacing can be off by up to half a device pixel per character. At the head unit's scale of 1 this is visible in small text at most.
- Edges of characters look slightly different in the browser and on the device.
- Session B decides. Until then no tolerance for comparing pictures is fixed.
