# 0003 — Shared engine in Kotlin Multiplatform

- Status: Accepted, **to be confirmed by Phase 0 spike 0.2**
- Date: 2026-12-15
- Blueprint: D3, question Q2 ([architecture 1.4](../blueprint/01-architecture.md#14-shared-rendering-logic-or-two-implementations-of-one-specification))

## Context

The project's central promise is that a theme looks and behaves in the car as it did in the browser. Sharing the renderer itself is ruled out by 0001. Two independent implementations of a written specification would drift apart in a volunteer project.

## Decision

Everything that *decides* what appears on screen is written once, in Kotlin Multiplatform, compiled for the JVM (launcher) and for JavaScript (Studio):

- parsing, validation, migration;
- token, component and screen-class resolution;
- expressions, conditions, UI state;
- layout and text layout;
- animation timing, display list, hit testing;
- the data simulator.

Each platform adds only a painter for the display list, plus input and data plumbing.

The JavaScript boundary is kept coarse: theme files and data go in as text, diagnostics and display lists come out as text and typed arrays. A thin hand-written TypeScript wrapper sits on top.

## Gate

Spike 0.2 passes if:

- the engine's JavaScript bundle is at most 600 KB compressed;
- layout and emission for 500 nodes take at most 4 ms (median) in a desktop browser and at most 16 ms on the head unit;
- the engine runs on Android 4.1 and on the head unit.

The [Phase 0 plan](../blueprint/06-phase-0-plan.md#spike-02--shared-engine) proposes one further criterion that was not in the roadmap: the display lists from the JVM and from JavaScript are identical, byte for byte, for the spike's fixtures. It also proposes the working rule that makes this achievable (one number type and a fixed rounding grid). Both become part of this record once the budgets are agreed.

If the spike fails, the project owner decides whether this record is superseded by the fallback below.

## Alternatives considered

- **Two engines behind one conformance suite** (Kotlin and TypeScript). This is the fallback. It doubles engine work; the fixtures and golden images are built either way.
- **Shared pixels** (Flutter, WebView or Compose Multiplatform on both sides): excluded by 0001.
- **A Rust core** compiled to WebAssembly and to a native Android library: runs everywhere, but raises the barrier for Android contributors and adds a native build chain.
- **A TypeScript engine in an embedded JavaScript runtime on Android:** start-up and memory cost on weak hardware.

## Consequences

- Engine features are built once and tested on both targets from the same source.
- The Studio's simulated data and the launcher's demo mode replay the same scenarios.
- The Kotlin-to-JavaScript export interface and its TypeScript typings are less mature than the rest of Kotlin; the coarse boundary contains that.
- Fewer web developers can change the engine.
- Kotlin/Wasm and Compose for Web are not used.
