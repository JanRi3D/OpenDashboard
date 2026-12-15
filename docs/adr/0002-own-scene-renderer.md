# 0002 — Own scene renderer on `android.graphics.Canvas`

- Status: Accepted
- Date: 2026-12-15
- Blueprint: D2 ([architecture 1.2](../blueprint/01-architecture.md#12-android-renderer), [3.2](../blueprint/01-architecture.md#32-scene-runtime-from-theme-to-frames))

## Context

The launcher's interface is not written in code. It arrives as data in a theme. The renderer must turn an arbitrary tree of themed nodes into pixels quickly on weak hardware, give exact control over layout, text and redraw, and behave like the Studio's preview. The API floor (0001) excludes most toolkits.

## Decision

The launcher draws themes with its own retained scene renderer:

- The engine (0003) produces a display list split into layers.
- Each layer is one lightweight Android `View` that replays its slice on `android.graphics.Canvas`.
- Only layers whose content changed are redrawn. Movement, scaling, rotation and fading are applied as View properties and need no redraw.
- No Jetpack Compose, Flutter, WebView or inflated widget hierarchy is used for themed content.

## Alternatives considered

- **Jetpack Compose** building composables from the theme at runtime: API 23+, and a second declarative layer under a format that is already declarative.
- **Classic View widgets** inflated from the theme: heavy for deep trees, version-specific measurement quirks.
- **Flutter:** API 21+, GPU risk on old chips, high memory baseline. The strongest alternative if old hardware were dropped.
- **WebView** running the Studio's code: unusable before Android 4.4, unpredictable engine versions afterwards.
- **Bundled Skia through the NDK:** best possible match with a Skia-based browser painter, but a native build chain, larger binaries and an own text stack. Kept possible: only the painter would change.

## Consequences

- The project owns drawing, hit testing, press feedback and scrolling for themed content.
- Text entry needs a native control placed over the scene.
- Accessibility services see nothing of a custom-drawn scene unless virtual nodes are exposed. This is planned after the MVP.
- The painter is small and replaceable, which keeps the Skia option open.
- Performance on the reference head unit is measured in Phase 0 (spike 0.4) before the design is built upon.
