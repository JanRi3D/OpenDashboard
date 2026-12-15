"""Spike 0.3: writes two test fonts whose three sets of vertical metrics all differ.

    python spikes/engine-kmp/tools/make_metrics_probe.py      (run from the repository root; needs fontTools)

A font file states its ascent and descent three times (tables hhea, OS/2 "typo" and OS/2 "win"), plus a
flag that says the typo set should be used. In both fonts under test the three sets are identical, so they
cannot show which set a platform picks. These probes are Outfit Regular (SIL Open Font License) with the
numbers changed and the family renamed, and nothing else:

    hhea 900 / 200 / gap 50      typo 800 / 300 / gap 100      win 1100 / 400

MetricsProbe.ttf has the "use typo metrics" flag cleared, MetricsProbeTypo.ttf has it set.
"""
from fontTools.ttLib import TTFont

SRC = 'spikes/engine-kmp/fonts/Outfit-Regular.ttf'
for name, use_typo in (('MetricsProbe', False), ('MetricsProbeTypo', True)):
    font = TTFont(SRC)
    font['hhea'].ascent, font['hhea'].descent, font['hhea'].lineGap = 900, -200, 50
    os2 = font['OS/2']
    os2.sTypoAscender, os2.sTypoDescender, os2.sTypoLineGap = 800, -300, 100
    os2.usWinAscent, os2.usWinDescent = 1100, 400
    os2.fsSelection = (os2.fsSelection | 0x80) if use_typo else (os2.fsSelection & ~0x80)
    for record in font['name'].names:
        if record.nameID in (1, 4, 6, 16):
            record.string = ('OD ' + name) if record.nameID != 6 else ('OD-' + name)
    font.save(f'spikes/engine-kmp/fonts/{name}.ttf')
    print(f'{name}.ttf written')
