# Theme format specification

**Draft. Format version 1 is not frozen.** Until the round trip between Studio and launcher has passed, anything here may change without a migration ([roadmap, working agreements](../docs/blueprint/05-roadmap.md#6-working-agreements)).

The agreed design is the [blueprint](../docs/blueprint/02-theme-format.md). This folder turns it into exact rules, chapter by chapter, as the engine implements them. A chapter describes what the engine does today and what its tests check. Where a rule had to be decided while building and is not in the blueprint, the chapter lists it at its end under "Decided while building", so it can be reviewed and changed.

| Path | Content |
|---|---|
| [format/packages.md](format/packages.md) | The `.odtheme` file: limits, hashes, installing, the personal part |
| [format/documents.md](format/documents.md) | The files of a theme: tokens, palettes, nodes, rules, actions, components, faults and limits |
| [format/layout.md](format/layout.md) | Screen classes and how every node gets its box |
| [format/display-list.md](format/display-list.md) | What the engine hands to a painter |
| [format/expressions.md](format/expressions.md) | Bindings and conditions: values, operators, functions, format styles |
| [format/data-keys.md](format/data-keys.md) | The values of a car: names, units, ranges |
| [format/providers.md](format/providers.md) | Car data apps: description, connection, what each side can rely on |
| [format/text.md](format/text.md) | Fonts, widths, pair kerning, line breaking, cutting with an ellipsis |
| `fixtures/` | Files the engine's tests read, the same files on every platform |
| `fixtures/fonts/` | Test fonts and the kerning values the engine must find. Outfit is licensed under the SIL Open Font License (`OFL-Outfit.txt`). The `ODTest-*.ttf` files are derived from it by [tools/fixtures/make_font_fixtures.py](../tools/fixtures/make_font_fixtures.py) under other names, as that licence requires |
| `fixtures/themes/minimal-black/` | The blueprint's example theme, reduced to what the engine implements, and the drawing operations every platform must produce for it. Its fonts are those in `fixtures/fonts/` |

Not written yet: migration between format versions (there is only one so far) and the JSON Schema.
