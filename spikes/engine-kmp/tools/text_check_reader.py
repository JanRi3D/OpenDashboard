"""Spike 0.3: checks the engine's font reader against an independent font library (fontTools).

    python spikes/engine-kmp/tools/text_check_reader.py       (run from the repository root)

For every glyph the test card uses: advance, bounding box, the character-to-glyph map, the fixed-width
digit alternates, and the outline (compared by area and centre of gravity after flattening the curves).
"""
import json
import sys

from fontTools.pens.basePen import decomposeQuadraticSegment
from fontTools.pens.recordingPen import DecomposingRecordingPen
from fontTools.ttLib import TTFont

ROOT = 'spikes/engine-kmp'
card = json.load(open(f'{ROOT}/fixtures/textcard.json', encoding='utf-8'))


def curve(p0, c, p1, n=16):
    return [((1 - t) ** 2 * p0[0] + 2 * (1 - t) * t * c[0] + t * t * p1[0], (1 - t) ** 2 * p0[1] + 2 * (1 - t) * t * c[1] + t * t * p1[1])
            for t in [i / n for i in range(1, n + 1)]]


def area_centre(contours):
    area = cx = cy = 0.0
    for pts in contours:
        for i in range(len(pts)):
            x0, y0 = pts[i]
            x1, y1 = pts[(i + 1) % len(pts)]
            cross = x0 * y1 - x1 * y0
            area += cross
            cx += (x0 + x1) * cross
            cy += (y0 + y1) * cross
    area /= 2
    return area, cx / (6 * area), cy / (6 * area)


def engine(path):
    out, pts, i = [], None, 0
    while i < len(path):
        op = path[i]
        if op == 0:
            pts = [(path[i + 1] / 2, path[i + 2] / 2)]
            i += 3
        elif op == 1:
            pts.append((path[i + 1] / 2, path[i + 2] / 2))
            i += 3
        elif op == 2:
            pts += curve(pts[-1], (path[i + 1] / 2, path[i + 2] / 2), (path[i + 3] / 2, path[i + 4] / 2))
            i += 5
        else:
            out.append(pts)
            i += 1
    return out


def library(font, name):
    glyphs = font.getGlyphSet()
    pen = DecomposingRecordingPen(glyphs)
    glyphs[name].draw(pen)
    out, pts = [], None
    for op, args in pen.value:
        if op == 'moveTo':
            pts = [args[0]]
        elif op == 'lineTo':
            pts.append(args[0])
        elif op == 'qCurveTo':
            if args[-1] is None:
                off = list(args[:-1])
                start = ((off[-1][0] + off[0][0]) / 2, (off[-1][1] + off[0][1]) / 2)
                pts = [start]
                for c, p in decomposeQuadraticSegment(off + [start]):
                    pts += curve(pts[-1], c, p)
            else:
                for c, p in decomposeQuadraticSegment(args):
                    pts += curve(pts[-1], c, p)
        elif op in ('closePath', 'endPath'):
            out.append(pts)
    return out


checked = wrong = 0
for index, entry in enumerate(card['fonts']):
    font = TTFont(f"{ROOT}/fonts/{entry['name']}.ttf")
    order, advances, glyf, cmap = font.getGlyphOrder(), font['hmtx'], font['glyf'], font.getBestCmap()
    assert entry['unitsPerEm'] == font['head'].unitsPerEm
    assert entry['ascent'] == font['hhea'].ascent and entry['descent'] == -font['hhea'].descent
    for gid, info in entry['glyphs'].items():
        name = order[int(gid)]
        checked += 1
        ok = info['advance'] == advances[name][0]
        glyph = glyf[name]
        if glyph.numberOfContours == 0:
            ok = ok and info['box'] == [] and info['path'] == []
        else:
            ok = ok and info['box'] == [glyph.xMin, glyph.yMin, glyph.xMax, glyph.yMax]
            a, b = area_centre(engine(info['path'])), area_centre(library(font, name))
            ok = ok and abs(a[0] - b[0]) <= 0.5 and abs(a[1] - b[1]) <= 0.01 and abs(a[2] - b[2]) <= 0.01
        if not ok:
            wrong += 1
            print('MISMATCH', entry['name'], name)
    for sample in card['samples']:
        if sample['font'] != index:
            continue
        for (char, gid, _, _) in sample['glyphs']:
            expected = cmap[char] + ('.tf' if sample['digits'] == 'tnum' and 48 <= char <= 57 else '')
            if order[gid] != expected:
                wrong += 1
                print('WRONG GLYPH', sample['id'], chr(char), order[gid], expected)
print(f'{checked} glyphs checked, {wrong} mismatches')
sys.exit(1 if wrong else 0)
