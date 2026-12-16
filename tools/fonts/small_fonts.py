"""Writes the fonts of the default theme and of the launcher's own pages: Outfit without what neither of them uses.

    python tools/fonts/small_fonts.py        (run from the repository root; needs fontTools)

The complete fonts are in spec/fixtures/fonts. Every letter and sign stays, and so does pair kerning, the only
typographic feature the engine knows (decision record 0018). What goes: ligatures and other variants of a glyph, separate
accents, glyph names. Outfit's licence (SIL Open Font License) allows it and reserves no font name.
"""
import io
import os

from fontTools import subset
from fontTools.ttLib import TTFont

SOURCE = 'spec/fixtures/fonts'
TARGETS = ['themes/minimal-black/assets/fonts', 'app/src/main/system/assets/fonts']
NAMES = ['Outfit-ExtraLight.ttf', 'Outfit-Regular.ttf', 'Outfit-Medium.ttf']
ACCENTS = range(0x2BC, 0x329)
LIGATURES = range(0xFB00, 0xFB07)


def small(path):
    options = subset.Options()
    options.layout_features = ['kern']
    options.hinting = False
    options.notdef_outline = True
    options.glyph_names = False
    options.name_IDs = [0, 1, 2, 3, 4, 5, 6, 13, 14]
    options.drop_tables += ['GDEF', 'GSUB', 'STAT', 'gasp']
    options.recalc_timestamp = False
    font = subset.load_font(path, options)
    subsetter = subset.Subsetter(options)
    subsetter.populate(unicodes=[c for c in font.getBestCmap() if c not in ACCENTS and c not in LIGATURES])
    subsetter.subset(font)
    out = io.BytesIO()
    font.save(out)
    return out.getvalue()


def lines(path):
    """What decides where text goes: the font's height and the width of each character."""
    font = TTFont(path)
    glyphs, widths = font.getBestCmap(), font['hmtx'].metrics
    height = tuple(getattr(font['hhea'], n) for n in ('ascent', 'descent', 'lineGap'))
    return height, {c: widths[g][0] for c, g in glyphs.items()}


for name in NAMES:
    data = small(os.path.join(SOURCE, name))
    for target in TARGETS:
        with open(os.path.join(target, name), 'wb') as f:
            f.write(data)
    before, after = lines(os.path.join(SOURCE, name)), lines(os.path.join(TARGETS[0], name))
    assert before[0] == after[0] and all(before[1][c] == w for c, w in after[1].items())
    print(f'{name}: {os.path.getsize(os.path.join(SOURCE, name))} -> {len(data)} bytes, {len(after[1])} characters')
