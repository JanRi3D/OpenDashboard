# 0004 — Studio stack

- Status: Accepted
- Date: 2026-12-15
- Blueprint: D4 ([architecture 1.3](../blueprint/01-architecture.md#13-studio-canvas), [Studio](../blueprint/03-studio.md))

## Context

The Studio is a browser application for designing themes visually. Its preview must behave like the launcher. It should be free to host, usable offline, and later be servable by the head unit over plain HTTP.

## Decision

- **TypeScript**, strict mode, for all Studio code.
- **`studio-core`**: the document, every edit as a command with an inverse, history, selection, snapping, import and export. Plain TypeScript without a UI framework.
- **React** for the shell: panels, toolbar, dialogs. A thin layer over `studio-core`.
- **A custom Canvas 2D painter** that draws the engine's display list. The Studio never interprets a theme itself.
- **A separate editing overlay** for handles, guides and rulers.
- **Static web app, local-first:** projects in IndexedDB, exchange by files, no server.
- Core functions must work without the browser's secure-context features (file-system access API, service workers), because those are missing when the head unit serves the Studio.

## Alternatives considered

- **SVG or DOM per node:** the browser's layout and text engine would decide the result.
- **Konva.js, Fabric.js:** bring their own scene graph and text layout, which would have to be kept in step with the engine.
- **CanvasKit (Skia in WebAssembly):** plan B for the painter if Canvas 2D deviates too much from Android in Phase 0.
- **Vue, Svelte:** viable. React was chosen for the contributor pool and for mature editor building blocks, not for general popularity. Because the shell is thin, this choice is cheap to revisit.

## Consequences

- Selection, transforms and snapping are built by the project.
- The Studio's scope must be limited deliberately; the scope table in the blueprint is the contract.
- No accounts, no collaboration and no cloud storage in the first releases.
