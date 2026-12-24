"""Cuts the Barlow fonts down to what the app draws.

    python tools/fonts.py <folder with Barlow-Regular.ttf, -Medium.ttf, -SemiBold.ttf>

Needs fontTools and the complete Barlow 1.4 from https://github.com/jpt/barlow.
Digits of equal width are a font feature that Android can only switch on from 5.0. They are
therefore put on the private code points U+E030 to U+E039, where Label looks for them.
"""
import pathlib
import sys

from fontTools import subset
from fontTools.ttLib import TTFont

DIGITS = ["zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine"]
CHARS = [*range(0x20, 0x7F), *range(0xA0, 0x180), *range(0x218, 0x21C), 0x2C6, 0x2C7, 0x2DA, 0x2DC,
         0x2013, 0x2014, 0x2018, 0x2019, 0x201A, 0x201C, 0x201D, 0x201E, 0x2022, 0x2026, 0x2039, 0x203A,
         0x20AC, 0x2122, 0x2212, *range(0xE030, 0xE03A)]

source = pathlib.Path(sys.argv[1])
target = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets/fonts"
for weight in ("Regular", "Medium", "SemiBold"):
    font = TTFont(source / f"Barlow-{weight}.ttf")
    for table in font["cmap"].tables:
        if table.isUnicode():
            for i, name in enumerate(DIGITS):
                table.cmap[0xE030 + i] = name + ".tf"
    options = subset.Options()
    options.layout_features = ["kern"]
    options.name_IDs = [0, 1, 2, 3, 4, 5, 6, 13, 14]
    options.name_languages = [0x409]
    options.hinting = False
    options.glyph_names = False
    options.notdef_outline = True
    cutter = subset.Subsetter(options)
    cutter.populate(unicodes=CHARS)
    cutter.subset(font)
    out = target / f"Barlow-{weight}.ttf"
    subset.save_font(font, out, options)
    print(out.name, out.stat().st_size, "bytes,", len(font.getGlyphOrder()), "glyphs")
