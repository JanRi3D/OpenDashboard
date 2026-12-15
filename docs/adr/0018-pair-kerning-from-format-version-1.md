# 0018 — Pair kerning in the engine from format version 1

- Status: Accepted
- Date: 2026-12-15
- Supersedes: the "no kerning" parts of [0009](0009-engine-owned-text-layout.md) (the fourth point of its decision and its first consequence). The rest of 0009 stands.
- Blueprint: [theme format 7.4](../blueprint/02-theme-format.md#74-text); evidence in the [Phase 0 report, 5.8](../reports/phase-0.md#58-kerning-a-decision-that-should-not-wait)

## Context

Record 0009 left kerning out of version 1 and assumed it could be added later without changing themes. Spike 0.3 measured what that assumption costs. With the font's kerning, the reference clock `12:47` at 128 units is 7 px narrower and a 432 px line of body text is 4 px narrower. Kerning changes the width of nearly every text. Adding it after themes exist would therefore move layouts that hug their text, in every theme already published. It is cheap now and a compatibility break later.

The reference design was drawn in a browser, which kerns. Without kerning the launcher could not reproduce its text widths.

## Decision

- The engine applies **pair kerning from the font file** from theme format version 1 on. It is part of what a text's width means in the format.
- Source, in this order: the font's `kern` feature in its glyph positioning table (`GPOS`), pair adjustments by glyph pair and by glyph class, including lookups reached through extension; if the font has no such feature, its older `kern` table (format 0, horizontal). Only the horizontal advance adjustment of a pair is used.
- Which lookups apply is decided by a fixed rule in the engine: the default language system of the script `DFLT`, else `latn`, else the first script the font lists. It never depends on the platform, the device language or the text.
- Kerning applies between neighbouring glyphs of one text in one font and size. Letter spacing (`tracking`) is added on top.
- **Fixed-width digits are never kerned**: a pair is skipped when either glyph is a digit set with `digits: "tabular"`. A running clock keeps its positions.
- No switch in version 1. A per-style way to turn kerning off can be added later without changing existing themes, because the default stays on.
- Still out of version 1, as in 0009: ligatures, contextual adjustments, mark positioning, and anything that needs more than one glyph per character.

## Alternatives considered

- **No kerning in version 1, add it later** (0009 as written): the least work now. Rejected because the later change alters every existing theme's text widths, or needs a per-theme compatibility switch that then lives forever.
- **Leave kerning to each platform:** not available. The engine places every glyph (0009, confirmed by spike 0.3), and Android 4.x applies no kerning of its own.
- **Read `GPOS` only, ignore the older `kern` table:** slightly less code. Rejected because adding the older table later would repeat the same compatibility break for themes that use such fonts.

## Consequences

- The font reader grows by the positioning table's script, feature and lookup lists, pair adjustment in both forms, class definitions, and the older `kern` table. Coverage tables are shared with the substitution reader written in spike 0.3. This is more than that reader, and small against the bundle budget (the whole engine with font reader is 25 KB of 600 KB).
- Kerning is looked up when a text is laid out, not when a frame is drawn. It must stay inside the layout budget of spike 0.2 and follow its rules: no 64-bit integers and no allocation on the per-frame path.
- The engine's text widths should now agree with what current browsers and current Android measure for the same font, apart from features the engine does not apply. That gives Phase 1 an independent check, in addition to comparing against a font library in the engine's tests.
- Kerned strings become part of the conformance fixtures, so that every runtime produces the same positions.
- Outfit, the font of the reference design, keeps its kerning in `GPOS` as one lookup with both pair forms and has no older `kern` table. Both paths still need a test font each.
