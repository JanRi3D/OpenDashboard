"""Spike 0.3: measures where each glyph of the text test card ended up on every platform.

    python spikes/engine-kmp/tools/text_analyze.py            (run from the repository root)

Reads   spikes/engine-kmp/fixtures/textcard.json            the card as the engine wrote it
        spikes/engine-kmp/web/results/text/<platform>/*.png  the pictures each platform drew
Writes  spikes/engine-kmp/web/results/text/analysis.txt      tables
        spikes/engine-kmp/web/results/text/analysis.json     the same as numbers
        spikes/engine-kmp/web/results/text/compare-clock.png the clock on every platform, enlarged

Method. For every glyph the engine placed, this script draws the glyph's outline itself (non-zero fill,
exact coverage, independent of every platform) at the position the engine intended. It then finds the
shift at which that drawing fits the platform's picture best (least squares, with a free brightness
factor). That shift, in device pixels, is the glyph's position error on that platform. The budget
compares these errors between platforms: no glyph may sit more than 0.5 px apart.

A first version compared centres of gravity of brightness. That turned out to measure the edge treatment
of each drawing library as well as the position (a library that boosts the contrast of thin strokes
moves the centre of gravity of a "2" by 0.6 px without moving the glyph), so it was replaced.
"""
import glob
import json
import os
import sys

import numpy as np
from PIL import Image, ImageDraw

ROOT = 'spikes/engine-kmp'
OUT = f'{ROOT}/web/results/text'
SCALES = {'080': 0.8, '100': 1.0, '150': 1.5}
BUDGET = 0.5

card = json.load(open(f'{ROOT}/fixtures/textcard.json', encoding='utf-8'))


# ---------- reference: centre of gravity and area of each outline, non-zero fill ----------

def flatten(path):
    """Path commands in half font units -> list of closed polylines in font units."""
    contours, pts, i = [], None, 0
    while i < len(path):
        op = path[i]
        if op == 0:
            pts = [(path[i + 1] / 2, path[i + 2] / 2)]
            i += 3
        elif op == 1:
            pts.append((path[i + 1] / 2, path[i + 2] / 2))
            i += 3
        elif op == 2:
            x0, y0 = pts[-1]
            cx, cy, x1, y1 = path[i + 1] / 2, path[i + 2] / 2, path[i + 3] / 2, path[i + 4] / 2
            for k in range(1, 17):
                t = k / 16
                pts.append(((1 - t) ** 2 * x0 + 2 * (1 - t) * t * cx + t * t * x1,
                            (1 - t) ** 2 * y0 + 2 * (1 - t) * t * cy + t * t * y1))
            i += 5
        else:
            contours.append(pts)
            i += 1
    return contours


def reference(path):
    """(area, centre x, centre y) in font units of the non-zero fill; rows sampled every quarter unit."""
    contours = flatten(path)
    if not contours:
        return None
    ys = [p[1] for c in contours for p in c]
    lo, hi = np.floor(min(ys)) - 1, np.ceil(max(ys)) + 1
    rows = np.arange(lo + 0.125, hi, 0.25)
    crossings = [[] for _ in rows]
    for c in contours:
        for k in range(len(c)):
            (x0, y0), (x1, y1) = c[k], c[(k + 1) % len(c)]
            if y0 == y1:
                continue
            d = 1 if y1 > y0 else -1
            a, b = (y0, y1) if y0 < y1 else (y1, y0)
            first = int(np.ceil((a - rows[0]) / 0.25))
            last = int(np.ceil((b - rows[0]) / 0.25))  # exclusive
            for r in range(max(first, 0), min(last, len(rows))):
                yc = rows[r]
                crossings[r].append((x0 + (yc - y0) * (x1 - x0) / (y1 - y0), d))
    length = mx = my = 0.0
    for r, row in enumerate(crossings):
        row.sort()
        winding = 0
        for (x, d), (xn, _) in zip(row, row[1:]):
            winding += d
            if winding != 0:
                length += xn - x
                mx += (xn * xn - x * x) / 2
                my += rows[r] * (xn - x)
    return length * 0.25, mx / length, my / length


refs = []
for font in card['fonts']:
    refs.append({int(g): reference(info['path']) for g, info in font['glyphs'].items()})


# ---------- the script's own drawing of a glyph, and the best-fit shift ----------

SUB = 8  # cells per device pixel, both ways
PAD = 2  # pixels of margin around the window, so the drawing can be shifted


def fine_drawing(contours, k, gx, gy, win):
    """Coverage of the outline on a grid of 1/8 px cells over the window plus margin."""
    x0, y0, x1, y1 = win
    ox, oy = x0 - PAD, y0 - PAD
    cols, rows = (x1 - x0 + 2 * PAD) * SUB, (y1 - y0 + 2 * PAD) * SUB
    crossings = [[] for _ in range(rows)]
    for c in contours:
        n = len(c)
        for i in range(n):
            ax, ay = c[i]
            bx, by = c[(i + 1) % n]
            ax, ay, bx, by = (gx + ax * k - ox) * SUB, (gy - ay * k - oy) * SUB, (gx + bx * k - ox) * SUB, (gy - by * k - oy) * SUB
            if ay == by:
                continue
            d = 1 if by > ay else -1
            lo, hi = (ay, by) if ay < by else (by, ay)
            first, last = max(int(np.ceil(lo - 0.5)), 0), min(int(np.ceil(hi - 0.5)), rows)
            for r in range(first, last):
                crossings[r].append((ax + (r + 0.5 - ay) * (bx - ax) / (by - ay), d))
    grid = np.zeros((rows, cols))
    for r, row in enumerate(crossings):
        if not row:
            continue
        row.sort()
        winding = 0
        line = grid[r]
        for (xa, d), (xb, _) in zip(row, row[1:]):
            winding += d
            if winding == 0:
                continue
            a, b = max(xa, 0.0), min(xb, float(cols))
            if b <= a:
                continue
            ia, ib = int(a), int(b)
            if ia == ib:
                line[ia] += b - a
            else:
                line[ia] += ia + 1 - a
                line[ia + 1:ib] += 1.0
                if ib < cols:
                    line[ib] += b - ib
    return np.minimum(grid, 1.0)


def shifted(grid, sx, sy, h, w):
    """The drawing moved right by sx and down by sy cells, at pixel resolution."""
    top, left = PAD * SUB - sy, PAD * SUB - sx
    return grid[top:top + h * SUB, left:left + w * SUB].reshape(h, SUB, w, SUB).mean(axis=(1, 3))


def best_fit(picture, grid):
    """(dx, dy, brightness factor): where the platform's picture of the glyph sits relative to the drawing."""
    h, w = picture.shape
    sx = sy = 0
    limit = PAD * SUB - 2
    seen = set()
    dx = dy = 0.0
    gain = 1.0
    for _ in range(8):
        base = shifted(grid, sx, sy, h, w)
        gx = (shifted(grid, sx + 2, sy, h, w) - shifted(grid, sx - 2, sy, h, w)) / (4 / SUB)
        gy = (shifted(grid, sx, sy + 2, h, w) - shifted(grid, sx, sy - 2, h, w)) / (4 / SUB)
        m = np.stack([base.ravel(), gx.ravel(), gy.ravel()], axis=1)
        sol, *_ = np.linalg.lstsq(m, picture.ravel(), rcond=None)
        gain = sol[0]
        if gain <= 0.05:
            return None
        dx, dy = sx / SUB + sol[1] / gain, sy / SUB + sol[2] / gain
        nx = int(np.clip(round(dx * SUB), -limit, limit))
        ny = int(np.clip(round(dy * SUB), -limit, limit))
        if (nx, ny) == (sx, sy) or (nx, ny) in seen:
            break
        seen.add((sx, sy))
        sx, sy = nx, ny
    return dx, dy, gain


# ---------- the glyphs to measure, with their windows ----------

_plans = {}


def glyph_plan(scale, snapped=False):
    """One entry per measurable glyph: intended position, window, the script's own drawing, sample id, style."""
    key = (scale, snapped)
    if key in _plans:
        return _plans[key]
    plan = []
    for s in card['samples']:
        # Running text at small sizes has glyphs too close to separate; its copy on three lines is measured instead.
        if not s['lanes'] and s['style'] in ('caption', 'body'):
            continue
        font = card['fonts'][s['font']]
        k = s['size'] / 64 * scale / font['unitsPerEm']
        boxes = []
        for (c, g, x, y) in s['glyphs']:
            info = font['glyphs'][str(g)]
            if not info['box']:
                boxes.append(None)
                continue
            gx, gy = x * scale / 64, y * scale / 64
            if snapped:
                gx, gy = float(np.floor(gx + 0.5)), float(np.floor(gy + 0.5))
            x0, y0, x1, y1 = info['box']
            boxes.append((gx + x0 * k, gy - y1 * k, gx + x1 * k, gy - y0 * k, gx, gy, g, c, y))
        for i, b in enumerate(boxes):
            if b is None:
                continue
            left = right = 2.5
            for j, o in enumerate(boxes):
                if o is None or j == i or o[8] != b[8]:
                    continue
                if o[0] >= b[2]:
                    right = min(right, (o[0] - b[2]) / 2)
                elif o[2] <= b[0]:
                    left = min(left, (b[0] - o[2]) / 2)
                else:
                    left = right = 0
            if left < 0.6 or right < 0.6:
                continue  # touches its neighbour: cannot be measured on its own
            area, cx, cy = refs[s['font']][b[6]]
            win = (int(np.floor(b[0] - left)), int(np.floor(b[1] - 2.5)), int(np.ceil(b[2] + right)), int(np.ceil(b[3] + 2.5)))
            plan.append({
                'sample': s['id'], 'style': s['style'], 'digits': s['digits'], 'char': chr(b[7]), 'index': i,
                'area': area * k * k, 'win': win,
                'grid': fine_drawing(flatten(font['glyphs'][str(b[6])]['path']), k, b[4], b[5], win),
            })
    _plans[key] = plan
    return plan


def load(path):
    rgb = np.asarray(Image.open(path).convert('RGB')).astype(np.float64)
    spread = float(np.abs(rgb[:, :, 0] - rgb[:, :, 2]).max())
    return rgb.mean(axis=2) / 255.0, spread


def measure(img, plan, limit_w, limit_h):
    """Position error (dx, dy) and ink ratio per glyph; None where the glyph is not wholly in the picture."""
    out = []
    for g in plan:
        x0, y0, x1, y1 = g['win']
        if x0 < 0 or y0 < 0 or x1 > limit_w or y1 > limit_h:
            out.append(None)
            continue
        w = img[y0:y1, x0:x1]
        total = w.sum()
        if total < 0.05 * g['area'] or total == 0:
            out.append(None)
            continue
        fit = best_fit(w, g['grid'])
        out.append(None if fit is None else (fit[0], fit[1], total / g['area']))
    return out


# ---------- collect the pictures ----------

def variants():
    """(platform label, directory, file suffix). The first group is what the budget is judged on."""
    main, extra = [], []
    for d in sorted(glob.glob(f'{OUT}/*/')):
        name = os.path.basename(os.path.dirname(d))
        if name.startswith('android'):
            main += [(f'{name} bitmap', d, '-sw'), (f'{name} screen', d, '-hw')]
            extra += [(f'{name} bitmap, Paint untouched', d, '-sw-plain'), (f'{name} screen, Paint untouched', d, '-hw-plain'),
                      (f'{name} screen, software layer', d, '-hw-swlayer')]
        else:
            main.append((name, d, ''))
    return main, extra


def picture(d, candidate, label, suffix, shift=False):
    if shift:
        p = f'{d}{candidate}-{label}-shift{suffix}.png'
    else:
        p = f'{d}{candidate}-{label}{suffix}.png'
    return p if os.path.exists(p) else None


lines = []
result = {'budgetPx': BUDGET, 'perPlatform': [], 'budget': [], 'sensitivity': [], 'candidateA': [], 'pixels': [], 'ink': []}
CANDIDATES = {'B': 'B (engine positions, platform draws the characters)',
              'S': 'S (as B, positions rounded to whole pixels)',
              'C': 'C (engine positions and outlines, platform fills paths)'}


def say(text=''):
    lines.append(text)
    print(text, flush=True)


main, extra = variants()
say('Spike 0.3: glyph positions on the text test card')
say(f'Platforms: {", ".join(v[0] for v in main)}')
say('"bitmap" = drawn into a bitmap by Android (software); "screen" = drawn to the screen through Android\'s')
say('normal hardware path, on these emulators over a software graphics chip, not a real one.')
say(f'Position = shift of best fit against the outline. Budget between platforms: {BUDGET} px.')
say()

measurements = {}  # (candidate, label, platform) -> list
coloured = {}
levels = {}
for candidate in CANDIDATES:
    for label, scale in SCALES.items():
        plan = glyph_plan(scale, snapped=candidate == 'S')
        w, h = int(np.ceil(card['width'] * scale)), int(np.ceil(card['height'] * scale))
        for group in (main, extra):
            for (name, d, suffix) in group:
                p = picture(d, candidate, label, suffix)
                if p is None:
                    continue
                img, spread = load(p)
                coloured[name] = max(coloured.get(name, 0), spread)
                area = img[:min(h, img.shape[0]), :min(w, img.shape[1])]
                levels[(candidate, name)] = max(levels.get((candidate, name), 0), len(np.unique(np.round(area * 255))))
                measurements[(candidate, label, name)] = measure(img, plan, min(w, img.shape[1]), min(h, img.shape[0]))

# A picture with only black and white has no edge smoothing at all.
unsmoothed = {key for key, n in levels.items() if n <= 4}

say('1. Position error against the intended position, per platform (device pixels)')
say('   columns: glyphs measured | mean dx, dy | worst |dx|, |dy|')
for candidate, title in CANDIDATES.items():
    for label, scale in SCALES.items():
        say(f'   candidate {title}, scale {scale}')
        for group, note in ((main, None), (extra, '     -- for the record, not part of the budget --')):
            shown = False
            for (name, d, suffix) in group:
                m = measurements.get((candidate, label, name))
                if m is None:
                    continue
                v = np.array([x[:2] for x in m if x is not None])
                if len(v) == 0:
                    continue
                if note and not shown:
                    say(note)
                    shown = True
                flag = '   NO EDGE SMOOTHING' if (candidate, name) in unsmoothed else ''
                say(f'     {name:38s} {len(v):3d} | {v[:, 0].mean():+.3f} {v[:, 1].mean():+.3f} | {np.abs(v[:, 0]).max():.3f} {np.abs(v[:, 1]).max():.3f}{flag}')
                result['perPlatform'].append({'candidate': candidate, 'scale': scale, 'platform': name, 'glyphs': len(v),
                                              'meanDx': round(float(v[:, 0].mean()), 4), 'meanDy': round(float(v[:, 1].mean()), 4),
                                              'worstDx': round(float(np.abs(v[:, 0]).max()), 4), 'worstDy': round(float(np.abs(v[:, 1]).max()), 4),
                                              'edgeSmoothing': (candidate, name) not in unsmoothed})
say()


def between(candidate, label, scale, names):
    """Per style: the largest distance of one glyph between two of the given platforms."""
    plan = glyph_plan(scale, snapped=candidate == 'S')
    rows = []
    for style in ('clock', 'reading', 'caption', 'body'):
        worst, pair, count = [0.0, 0.0], ['', ''], 0
        for i, g in enumerate(plan):
            if g['style'] != style:
                continue
            vals = [(n, measurements[(candidate, label, n)][i]) for n in names]
            vals = [(n, v) for n, v in vals if v is not None]
            if len(vals) < 2:
                continue
            count += 1
            for axis in (0, 1):
                lo = min(vals, key=lambda t: t[1][axis])
                hi = max(vals, key=lambda t: t[1][axis])
                if hi[1][axis] - lo[1][axis] > worst[axis]:
                    worst[axis] = hi[1][axis] - lo[1][axis]
                    pair[axis] = f"'{g['char']}' {lo[0]} / {hi[0]}"
        if count:
            rows.append((style, count, worst, pair))
    return rows


say('2. The budget: how far apart the same glyph sits on two platforms (device pixels)')
say('   per style: the largest difference in x and in y over all glyphs and all pairs of platforms, and the pair')
for candidate, title in CANDIDATES.items():
    sets = [('all platforms', [v[0] for v in main])]
    without = [v[0] for v in main if (candidate, v[0]) not in unsmoothed]
    if len(without) != len(main):
        sets.append(('without the platforms that drew no edge smoothing', without))
    for set_name, names in sets:
        verdicts = []
        say(f'   candidate {title}, {set_name}')
        for label, scale in SCALES.items():
            present = [n for n in names if (candidate, label, n) in measurements]
            for style, count, worst, pair in between(candidate, label, scale, present):
                ok = max(worst) <= BUDGET
                verdicts.append(ok)
                say(f'     scale {scale} {style:8s} {count:3d} glyphs  x {worst[0]:.3f}  y {worst[1]:.3f}  {"ok  " if ok else "OVER"}'
                    f'   x: {pair[0]}; y: {pair[1]}')
                result['budget'].append({'candidate': candidate, 'platforms': set_name, 'scale': scale, 'style': style, 'glyphs': count,
                                         'worstX': round(worst[0], 4), 'worstY': round(worst[1], 4), 'withinBudget': bool(ok),
                                         'pairX': pair[0], 'pairY': pair[1]})
        say(f'     => {sum(verdicts)} of {len(verdicts)} rows within the budget')
say()

say('3. Would the measurement notice? One reading ("104") is drawn 1 px to the right in a second picture.')
for candidate in CANDIDATES:
    plan = glyph_plan(1.0, snapped=candidate == 'S')
    for (name, d, suffix) in main:
        base, moved = picture(d, candidate, '100', suffix), picture(d, candidate, '100', suffix, shift=True)
        if not base or not moved:
            continue
        a, _ = load(base)
        b, _ = load(moved)
        w, h = min(card['width'], a.shape[1]), min(card['height'], a.shape[0])
        ma, mb = measurements[(candidate, '100', name)], measure(b, plan, w, h)
        shifted_by = [mb[i][0] - ma[i][0] for i, g in enumerate(plan) if g['sample'] == 'reading-cell-104' and ma[i] and mb[i]]
        others = [abs(mb[i][0] - ma[i][0]) for i, g in enumerate(plan) if g['sample'] != 'reading-cell-104' and ma[i] and mb[i]]
        if not shifted_by:
            continue
        say(f'   {candidate} {name:18s} the three shifted glyphs moved by {min(shifted_by):.3f} to {max(shifted_by):.3f} px; all others by at most {max(others):.3f} px')
        result['sensitivity'].append({'candidate': candidate, 'platform': name, 'shiftedMin': round(min(shifted_by), 4),
                                      'shiftedMax': round(max(shifted_by), 4), 'othersMax': round(max(others), 4)})
say()

say('4. Candidate A (the platform places the text): where each text ends, per platform (device pixels at scale 1.0)')
say('   The engine cannot know these positions in advance; they are only measured here.')
for s in card['samples']:
    if s['lanes']:
        continue
    font = card['fonts'][s['font']]
    k = s['size'] / 64 / font['unitsPerEm']
    x0 = int(s['x'] / 64) - 6
    x1 = min(card['width'], int((s['x'] + s['advance']) / 64) + 30)
    for o in card['samples']:  # stop before the next text on the same line
        if not o['lanes'] and o['baseline'] == s['baseline'] and o['x'] > s['x']:
            x1 = min(x1, int(o['x'] / 64) - 6)
    y0 = int(s['baseline'] / 64 - font['ascent'] * k)
    y1 = int(s['baseline'] / 64 + font['descent'] * k)
    ends = []
    for (name, d, suffix) in main:
        p = picture(d, 'A', '100', suffix)
        if not p:
            continue
        img, _ = load(p)
        if x1 > img.shape[1]:
            continue
        cols = np.where(img[max(y0, 0):y1, x0:x1].max(axis=0) > 0.25)[0]
        if len(cols):
            ends.append((name, x0 + int(cols.min()), x0 + int(cols.max()) + 1))
    if len(ends) > 1:
        rights = [e[2] for e in ends]
        groups = {}
        for e in ends:
            groups.setdefault(e[2], []).append(e[0])
        say(f"   {s['id']:18s} right end at " + '; '.join(f'{x}: {", ".join(n)}' for x, n in sorted(groups.items())) +
            f'   => {max(rights) - min(rights)} px apart')
        result['candidateA'].append({'sample': s['id'], 'rightEnds': {e[0]: e[2] for e in ends}, 'rightSpread': max(rights) - min(rights)})
say()

say('5. How different the pictures are, pixel by pixel (brightness 0-255), scale 1.0')
say('   share of text pixels differing by more than 16 / 64 / 128, the largest and the mean difference')
for candidate in CANDIDATES:
    for label, scale in SCALES.items():
        loaded = []
        for (name, d, suffix) in main:
            p = picture(d, candidate, label, suffix)
            if p:
                loaded.append((name, load(p)[0]))
        for i in range(len(loaded)):
            for j in range(i + 1, len(loaded)):
                (na, a), (nb, b) = loaded[i], loaded[j]
                w = min(int(np.ceil(card['width'] * scale)), a.shape[1], b.shape[1])
                h = min(int(np.ceil(card['height'] * scale)), a.shape[0], b.shape[0])
                a2, b2 = a[:h, :w], b[:h, :w]
                ink = (a2 > 0.02) | (b2 > 0.02)
                diff = np.abs(a2 - b2)[ink] * 255
                if diff.size == 0:
                    continue
                row = {'candidate': candidate, 'scale': scale, 'a': na, 'b': nb, 'over16': round(float((diff > 16).mean()) * 100, 2),
                       'over64': round(float((diff > 64).mean()) * 100, 2), 'over128': round(float((diff > 128).mean()) * 100, 2),
                       'max': int(round(diff.max())), 'mean': round(float(diff.mean()), 2)}
                result['pixels'].append(row)
                if label == '100':
                    say(f"   {candidate} {na:17s} vs {nb:17s} {row['over16']:6.2f}% {row['over64']:6.2f}% {row['over128']:6.2f}%  max {row['max']:3d}  mean {row['mean']:.1f}")
say()

say('6. How heavy the thin clock digits come out: brightness sum / true outline area (1.00 = exact)')
for candidate in CANDIDATES:
    for label, scale in SCALES.items():
        plan = glyph_plan(scale, snapped=candidate == 'S')
        parts = []
        for (name, d, suffix) in main:
            m = measurements.get((candidate, label, name))
            if not m:
                continue
            v = [m[i][2] for i, g in enumerate(plan) if g['style'] == 'clock' and m[i]]
            if v:
                parts.append(f'{name} {np.mean(v):.2f}')
                result['ink'].append({'candidate': candidate, 'scale': scale, 'platform': name, 'ratio': round(float(np.mean(v)), 3)})
        say(f'   {candidate} scale {scale}: ' + ', '.join(parts))
say()
say('7. Coloured (LCD) edge smoothing found: ' + ', '.join(f'{n}: {"yes" if v > 8 else "no"}' for n, v in coloured.items() if 'untouched' not in n and 'layer' not in n))
say('   No edge smoothing at all: ' + (', '.join(f'candidate {c} on {n}' for c, n in sorted(unsmoothed)) or 'nowhere'))
result['budgetMet'] = {c: all(r['withinBudget'] for r in result['budget'] if r['candidate'] == c and r['platforms'] == 'all platforms') for c in CANDIDATES}
result['noEdgeSmoothing'] = [f'{c} on {n}' for c, n in sorted(unsmoothed)]

with open(f'{OUT}/analysis.txt', 'w', encoding='utf-8', newline='\n') as f:
    f.write('\n'.join(lines) + '\n')
with open(f'{OUT}/analysis.json', 'w', encoding='utf-8', newline='\n') as f:
    json.dump(result, f, indent=1)
    f.write('\n')

# ---------- a sheet for the eye: the thin clock on every platform, enlarged twice ----------
from PIL import ImageFont

label_font = ImageFont.truetype(f'{ROOT}/fonts/Outfit-Regular.ttf', 20)
columns = [('C', 'C: outlines as paths'), ('S', 'S: characters at whole pixels'), ('B', 'B: characters at exact positions')]
platforms = [v for v in main if any(picture(v[1], c, '100', v[2]) for c, _ in columns)]
sheet = Image.new('RGB', (len(columns) * 820 + 20, len(platforms) * 340 + 20), (32, 32, 32))
draw = ImageDraw.Draw(sheet)
for row, (name, d, suffix) in enumerate(platforms):
    for col, (candidate, title) in enumerate(columns):
        p = picture(d, candidate, '100', suffix)
        if not p:
            continue
        x, y = 20 + col * 820, 20 + row * 340
        crop = Image.open(p).convert('RGB').crop((420, 0, 820, 150)).resize((800, 300), Image.NEAREST)
        sheet.paste(crop, (x, y + 28))
        draw.text((x, y), f'{title}  |  {name}', fill=(255, 220, 120), font=label_font)
sheet.save(f'{OUT}/compare-clock.png')
