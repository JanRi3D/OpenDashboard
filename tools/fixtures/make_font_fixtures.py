"""Writes the font fixtures the engine's tests read, and the kerning values they must find.

    python tools/fixtures/make_font_fixtures.py        (run from the repository root; needs fontTools)

The engine reads pair kerning from two places (decision record 0018): the `kern` feature of the glyph
positioning table (GPOS), and the older `kern` table. Outfit, the reference design's font, only has the
first. So this script derives two more fonts from Outfit Regular (SIL Open Font License), renamed:

  ODTest-KernTable.ttf   no GPOS; an old `kern` table instead, with four subtables:
                         the pairs of Outfit, a second one that adds to them, one marked "minimum values"
                         and a vertical one, which both must be ignored, and one that replaces a value.
                         It also has no ellipsis character, so that cutting a text falls back to three dots.
  ODTest-Extension.ttf   Outfit's kerning lookup reached through extension records, plus a second lookup
                         whose values carry a placement in front of the advance.

The expected values in kerning-expected.txt are computed here with fontTools from the parsed tables, by code
that shares nothing with the engine's reader. A test then asks the engine for every pair of printable ASCII
characters and compares.

For the fonts with a GPOS table these values were also compared with what Chrome 158 and Edge 159 measure
(15 December 2026): all 9,025 pairs of each font agree. For the old `kern` table the engine follows the
OpenType specification, as FreeType does: a subtable marked "minimum" is ignored and one marked "override"
replaces the value so far. Chrome adds both up like ordinary subtables; real fonts hardly ever set either flag.
"""
import os

from fontTools.ttLib import TTFont, newTable
from fontTools.ttLib.tables import otTables
from fontTools.ttLib.tables._k_e_r_n import KernTable_format_0

DIR = 'spec/fixtures/fonts'
SOURCE = os.path.join(DIR, 'Outfit-Regular.ttf')
ALPHABET = list(range(0x20, 0x7F))


def rename(font, family):
    for record in font['name'].names:
        if record.nameID in (1, 4, 16):
            record.string = family
        elif record.nameID == 6:
            record.string = family.replace(' ', '')


def kern_lookups(font):
    """The pair lookups of the kern feature, by the engine's fixed rule for the language system."""
    gpos = font['GPOS'].table
    scripts = {record.ScriptTag: record.Script for record in gpos.ScriptList.ScriptRecord}
    order = [scripts.get('DFLT'), scripts.get('latn'), gpos.ScriptList.ScriptRecord[0].Script]
    language = next((s.DefaultLangSys for s in order if s is not None and s.DefaultLangSys is not None), None)
    if language is None:
        return None
    indices = set()
    found = False
    for feature_index in language.FeatureIndex:
        record = gpos.FeatureList.FeatureRecord[feature_index]
        if record.FeatureTag == 'kern':
            found = True
            indices.update(record.Feature.LookupListIndex)
    if not found:
        return None
    return [gpos.LookupList.Lookup[i] for i in sorted(indices)]


def advance_of(value):
    return (getattr(value, 'XAdvance', 0) or 0) if value is not None else 0


def gpos_kerning(font, left, right):
    total = 0
    for lookup in kern_lookups(font):
        for subtable in lookup.SubTable:
            if lookup.LookupType == 9:
                if subtable.ExtensionLookupType != 2:
                    continue
                subtable = subtable.ExtSubTable
            elif lookup.LookupType != 2:
                continue
            if left not in subtable.Coverage.glyphs:
                continue
            if subtable.Format == 1:
                pair_set = subtable.PairSet[subtable.Coverage.glyphs.index(left)]
                records = [r for r in pair_set.PairValueRecord if r.SecondGlyph == right]
                if not records:
                    continue
                total += advance_of(records[0].Value1)
                break
            class1 = subtable.ClassDef1.classDefs.get(left, 0)
            class2 = subtable.ClassDef2.classDefs.get(right, 0)
            if class1 >= subtable.Class1Count or class2 >= subtable.Class2Count:
                continue
            total += advance_of(subtable.Class1Record[class1].Class2Record[class2].Value1)
            break
    return total


def table_kerning(font, left, right):
    total = 0
    for subtable in font['kern'].kernTables:
        horizontal = subtable.coverage & 1
        if not horizontal or subtable.coverage & 6 or subtable.format != 0:
            continue
        value = subtable.kernTable.get((left, right))
        if value is None:
            continue
        total = value if subtable.coverage & 8 else total + value
    return total


def expected(path, kerning):
    font = TTFont(path)
    cmap = font.getBestCmap()
    lines = []
    for a in ALPHABET:
        for b in ALPHABET:
            value = kerning(font, cmap[a], cmap[b])
            if value:
                lines.append(f'{a} {b} {value}')
    return lines


def make_kern_table_font():
    font = TTFont(SOURCE, recalcTimestamp=False)  # the same bytes on every run
    cmap = font.getBestCmap()
    pairs = {}
    for a in ALPHABET:
        for b in ALPHABET:
            value = gpos_kerning(font, cmap[a], cmap[b])
            if value:
                pairs[(cmap[a], cmap[b])] = value

    def subtable(coverage, table):
        s = KernTable_format_0()
        s.version = 0
        s.format = 0
        s.coverage = coverage
        s.tupleIndex = None
        s.kernTable = table
        return s

    kern = newTable('kern')
    kern.version = 0
    kern.kernTables = [
        subtable(1, pairs),
        subtable(1, {(cmap[ord('A')], cmap[ord('V')]): -10, (cmap[ord('o')], cmap[ord('o')]): 12}),
        subtable(3, {(cmap[ord('A')], cmap[ord('V')]): -500}),   # minimum values: ignored
        subtable(0, {(cmap[ord('A')], cmap[ord('V')]): -700}),   # vertical: ignored
        subtable(9, {(cmap[ord('T')], cmap[ord('o')]): -1}),     # replaces what the earlier ones said
    ]
    font['kern'] = kern
    for tag in ('GPOS', 'GSUB', 'GDEF', 'STAT'):
        del font[tag]
    for subtable in font['cmap'].tables:
        subtable.cmap.pop(0x2026, None)
    rename(font, 'OD Test Kern Table')
    path = os.path.join(DIR, 'ODTest-KernTable.ttf')
    font.save(path)
    return path


def make_extension_font():
    font = TTFont(SOURCE, recalcTimestamp=False)  # the same bytes on every run
    cmap = font.getBestCmap()
    gpos = font['GPOS'].table
    lookup = kern_lookups(font)[0]
    wrapped = []
    for subtable in lookup.SubTable:
        extension = otTables.ExtensionPos()
        extension.Format = 1
        extension.ExtensionLookupType = 2
        extension.ExtSubTable = subtable
        wrapped.append(extension)
    lookup.SubTable = wrapped
    lookup.LookupType = 9

    # A second lookup of the same feature. Its values have a placement in front of the advance,
    # so the advance is not the first number of the record.
    def value(placement, advance):
        v = otTables.ValueRecord()
        v.XPlacement = placement
        v.XAdvance = advance
        return v

    pair = otTables.PairPos()
    pair.Format = 1
    pair.Coverage = otTables.Coverage()
    pair.Coverage.glyphs = [cmap[ord('T')]]
    pair.ValueFormat1 = 0x5
    pair.ValueFormat2 = 0
    record = otTables.PairValueRecord()
    record.SecondGlyph = cmap[ord('o')]
    record.Value1 = value(7, -33)
    pair_set = otTables.PairSet()
    pair_set.PairValueRecord = [record]
    pair_set.PairValueCount = 1
    pair.PairSet = [pair_set]
    pair.PairSetCount = 1
    extra = otTables.Lookup()
    extra.LookupType = 2
    extra.LookupFlag = 0
    extra.SubTable = [pair]
    extra.SubTableCount = 1
    gpos.LookupList.Lookup.append(extra)
    gpos.LookupList.LookupCount = len(gpos.LookupList.Lookup)
    for record in gpos.FeatureList.FeatureRecord:
        if record.FeatureTag == 'kern':
            record.Feature.LookupListIndex.append(gpos.LookupList.LookupCount - 1)
            record.Feature.LookupCount = len(record.Feature.LookupListIndex)
    rename(font, 'OD Test Extension')
    path = os.path.join(DIR, 'ODTest-Extension.ttf')
    font.save(path)
    return path


def main():
    kern_table_font = make_kern_table_font()
    extension_font = make_extension_font()
    out = [
        '# Pair kerning the engine must find, in font units. Written by tools/fixtures/make_font_fixtures.py.',
        '# Lines: left character code, right character code, value. Pairs of U+0020 to U+007E that are',
        '# not listed have no kerning.',
    ]
    total = 0
    fonts = [(SOURCE, gpos_kerning)]
    fonts += [(os.path.join(DIR, name), gpos_kerning) for name in ('Outfit-ExtraLight.ttf', 'Outfit-Medium.ttf')]
    fonts += [(kern_table_font, table_kerning), (extension_font, gpos_kerning)]
    for path, kerning in fonts:
        lines = expected(path, kerning)
        total += len(lines)
        out.append('font ' + os.path.basename(path))
        out.extend(lines)
        print(f'{os.path.basename(path)}: {len(lines)} kerned pairs of {len(ALPHABET) ** 2}')
    with open(os.path.join(DIR, 'kerning-expected.txt'), 'w', encoding='utf-8', newline='\n') as f:
        f.write('\n'.join(out) + '\n')
    print(f'kerning-expected.txt written, {total} lines')


if __name__ == '__main__':
    main()
