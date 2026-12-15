# 0009 — Engine-owned text layout, bundled fonts

- Status: Accepted, **to be confirmed by Phase 0 spike 0.3**. Its "no kerning" parts are superseded by [0018](0018-pair-kerning-from-format-version-1.md).
- Date: 2026-12-15
- Blueprint: D9 ([theme format 7.4](../blueprint/02-theme-format.md#74-text))

## Context

Text is where a browser and Android differ most: measurement, kerning, letter spacing and line breaking all vary by platform and version. Android below API 21 offers neither letter spacing nor OpenType features such as fixed-width digits. The reference design relies on both.

## Decision

- The engine reads glyph widths directly from the font file and positions glyphs itself. Line breaks, ellipsis and alignment are decided once. Painters draw glyphs at given positions.
- Letter spacing, fixed-width digits and case conversion are implemented in the engine.
- Fonts are always shipped in the theme package or taken from a small family bundled with the launcher. Only static TTF and OTF files; no variable fonts in version 1.
- Version 1 uses simple shaping: one glyph per character, no kerning, no ligatures. Scripts that need contextual shaping or right-to-left layout fall back to the platform's text engine with a weaker guarantee of matching.

## Gate

Spike 0.3 compares this approach with plain platform measurement on Android 4.x, a current Android and three browser engines, using the reference design's text styles. It passes if glyph origins agree within half a device pixel across platforms, a running clock shows no jitter, and the thin weights are judged acceptable on the head unit's panel.

If platform measurement turns out to be sufficient and simpler, or if drawing glyph by glyph looks worse than drawing whole strings, this record is revised.

## Alternatives considered

- **Platform text layout on each side:** least work, largest risk of visible differences, and no letter spacing or fixed-width digits on Android 4.x.
- **The same shaping library on both sides** (HarfBuzz natively and in WebAssembly): best typography, but native code, large binaries and a higher barrier for contributors.

## Consequences

- No kerning in version 1. It can be added later from the same font tables without changing themes.
- Complex scripts are second-class at first.
- The engine contains a small font-table reader.
