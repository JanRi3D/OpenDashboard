# Text

Draft for format version 1. Design: [theme format 7.4](../../docs/blueprint/02-theme-format.md), [decision record 0018](../../docs/adr/0018-pair-kerning-from-format-version-1.md). Code: `engine/src/commonMain/kotlin/org/opendashboard/engine/layout/`.

The engine decides which glyphs a text consists of, how wide it is, where its lines break and where it is cut. The launcher and the Studio run the same code, so a label that fits in the Studio fits in the car. How the glyphs are then put on screen is the painter's part and still open (Phase 0 report, section 5.7).

## 1. Font files

Accepted: one font per file in TrueType or OpenType form (`.ttf`, `.otf`).

Refused with a message: font collections (`.ttc`), web fonts (`.woff`, `.woff2`), and files that lack one of the tables `head`, `maxp`, `hhea`, `hmtx`, `cmap`, a Unicode character map (format 12 or 4) or outlines, or whose table directory or design grid (16 to 16,384 units per em) is not plausible.

A damaged file is either refused when it is opened or, where the damage sits in a part that is only read later, answered with "no glyph", "width 0" or "no kerning". The reader never fails while a theme is running. A test opens 400 copies of a font with random bytes changed and files cut off at nine lengths.

A variable font is read at its default instance. Choosing a point on its axes is not part of this version.

## 2. Line metrics

Ascent, descent and line gap come from the `hhea` table. If the font sets the "use typographic metrics" flag (bit 7 of `fsSelection` in `OS/2`), they come from the typographic values of `OS/2` instead.

A style's `lineHeight` is a multiple of the font size. Without one, the line height is ascent plus descent plus line gap. The font's own height is centred in the line:

    firstBaseline = (lineHeight - (ascent + descent)) / 2 + ascent

Line `n` (counted from 0) has its baseline at `firstBaseline + n × lineHeight` below the top of the text. An empty text still occupies one line, so a value that becomes empty does not collapse its row.

## 3. From characters to glyphs

One glyph per character, from left to right. This version applies no ligatures and no contextual forms.

- A tab counts as a space. A line feed breaks the line. A carriage return and all other control characters are dropped.
- A character the font has no glyph for is drawn by the platform with a font of the device. Its width is what the platform measures, so nothing overlaps, but launcher and Studio may differ. It is counted, so the validator can name it. An engine without a platform to ask uses the font's "missing" glyph.
- A text with Hebrew, Arabic, Syriac, Thaana, Indic, Thai, Lao, Tibetan, Myanmar or Khmer characters is flagged. Such text is handed to the platform's text engine and is outside the promise that Studio and car match.
- The case setting of the style (capitals or small letters) is applied first, with the engine's own table ([expressions, section 7](expressions.md#7-capital-and-small-letters)).

## 4. Widths

The width of a line is the sum of its glyphs' advance widths from `hmtx`, plus between each two neighbours their pair kerning (section 5) and the style's tracking. Tracking is a fraction of the font size and may be negative. Nothing is added after the last glyph.

**Fixed-width digits.** With this setting each digit 0 to 9 occupies the width of the font's widest digit and stands centred in it. A pair with a digit on either side is not kerned. A clock therefore keeps its width and its colon stays in place through all 1,440 minutes of a day.

Widths are summed in the font's own units, where they are whole numbers, and multiplied by `size / unitsPerEm` once at the end. A text laid out again at exactly the width it was measured with keeps its lines.

## 5. Pair kerning

The engine takes kerning from the first of these the font has:

1. **The `kern` feature of the `GPOS` table.**
   - Script: `DFLT`, otherwise `latn`, otherwise the font's first script, taking the first of these that has a default language system. Languages are not distinguished.
   - All lookups of the `kern` features of that language system, in the order of the lookup list. Read are pair adjustments (type 2, formats 1 and 2), also when reached through extension records (type 9).
   - Within one lookup, the first subtable that covers the pair decides. The values of different lookups add up.
   - Only the horizontal advance of the first glyph is used. Placements, values for the second glyph and device or variation data are ignored.
2. **The older `kern` table**, version 0: subtables of format 0 that are horizontal and not cross-stream. Their values add up. Following the OpenType specification, a subtable marked "minimum" is ignored and one marked "override" replaces the sum so far.

A font with neither is set without kerning.

Checked against values computed independently with fontTools: all 9,025 pairs of the characters U+0020 to U+007E in five fonts (three weights of Outfit, one derived font with only a `kern` table, one with extension records and a second lookup). For the four fonts with `GPOS`, Chrome 158 and Edge 159 measure the same width for every one of these pairs. For the `kern` table Chrome differs in the two rare flags: it adds "minimum" and "override" subtables like ordinary ones.

## 6. Line breaks

- A line may break after a space, after a hyphen (`-` or U+2010), and before or after a Chinese, Japanese or Korean character.
- A line feed in the text always breaks.
- Spaces at the end of a line hang: they do not count towards its width, and a line never starts with the space it was broken at.
- A no-break space (U+00A0) does not allow a break.
- A word wider than the whole line is broken where the line is full. Each line holds at least one character, however narrow the box.
- There is no hyphenation and no justification.

## 7. Cutting

`maxLines` limits the number of lines. If the text needs more:

- **With an ellipsis**, characters are removed from the end of the last line, spaces first, until the line fits together with `…` (U+2026). If the font has no such glyph, three full stops are used. The ellipsis is kerned and tracked like any other character.
- **Without**, the remaining lines are dropped.

In both cases the result says that it was cut.

## 8. Result

Per glyph: the character, the glyph number in the font and the horizontal position from the start of its line. Per line: its first glyph and its width. For the whole text: the widest line, the height, the line height and the first baseline. Positions are in design units. Alignment is applied by whoever places the lines, from the line widths.

Laying out a text reuses the arrays of the previous result, so a value that changes every second creates no objects once the arrays are large enough.

## 9. Not in this version

- Glyph outlines in the main engine. Whether the painters need them depends on how text is drawn, which waits for the head unit (Phase 0 report, section 5.7).
- A chain of fallback fonts in the theme for characters its first font lacks.
- Right-to-left text and scripts that need shaping, beyond flagging them.
- Ligatures and other substitutions (`GSUB`), kerning by class against marks, vertical text.

## 10. Decided while building

Not in the blueprint; stated above as if settled, listed here for review.

1. Line metrics from `hhea` unless the font asks for typographic metrics.
2. The font's height is centred in the line.
3. An empty text keeps one line.
4. Fixed-width digits are centred in the width of the widest digit, not taken from a `tnum` feature.
5. The break rules of section 6, in particular hanging spaces and breaking long words anywhere.
6. Three full stops when the font has no ellipsis.
7. "Minimum" and "override" in the old `kern` table follow the specification, not Chrome.
8. A variable font is read at its default instance.
