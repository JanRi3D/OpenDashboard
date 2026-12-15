// Spike 0.3, browser side: draws the text test card three ways and hands the pictures to the runner.
//   A: the browser places and draws whole strings.
//   B: the engine places every glyph; the browser draws each character at the given position.
//   C: the engine places every glyph and supplies its outline; the browser fills paths.
//   S: as B, but every position is rounded to a whole device pixel first.
import { advanceSum, clockJitter, describeFont, missingGlyphs, textCardJson } from '../../engine/build/dist/js/productionLibrary/engine-kmp-engine.mjs';

interface Sample {
  id: string;
  style: string;
  font: number;
  size: number; // all lengths in sixty-fourths of a design unit
  tracking: number;
  digits: 'normal' | 'cell' | 'tnum';
  lanes: boolean;
  text: number[];
  x: number;
  baseline: number;
  glyphs: [char: number, glyph: number, x: number, baseline: number][];
  advance: number;
}
interface Font {
  name: string;
  weight: number;
  unitsPerEm: number;
  ascent: number;
  descent: number;
  glyphs: Record<string, { advance: number; box: number[]; path: number[] }>;
}
interface Card {
  width: number;
  height: number;
  samples: Sample[];
  fonts: Font[];
}
type Candidate = 'A' | 'B' | 'C' | 'S';

declare global {
  interface Window {
    odText?: { images: Record<string, string>; metrics: Record<string, unknown> };
    odError?: string;
  }
}

const SHIFTED = 'reading-cell-104';

function family(font: Font): string {
  return `OD-${font.name}`;
}

function draw(card: Card, candidate: Candidate, scale: number, shift: boolean): HTMLCanvasElement {
  const canvas = document.createElement('canvas');
  canvas.width = Math.ceil(card.width * scale);
  canvas.height = Math.ceil(card.height * scale);
  const ctx = canvas.getContext('2d')!;
  ctx.fillStyle = '#000';
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.fillStyle = '#fff';
  // Registration marks, so the analysis can check that a capture is aligned.
  ctx.fillRect(0, 0, 4, 4);
  ctx.fillRect(canvas.width - 4, 0, 4, 4);
  ctx.fillRect(0, canvas.height - 4, 4, 4);

  const k = scale / 64;
  ctx.textBaseline = 'alphabetic';
  for (const sample of card.samples) {
    const font = card.fonts[sample.font]!;
    const dx = shift && sample.id === SHIFTED ? 1 : 0;
    ctx.font = `${font.weight} ${sample.size * k}px "${family(font)}"`;
    if (candidate === 'A') {
      if (sample.lanes) continue;
      // Whatever the platform offers: letter spacing where the canvas has it, nothing for digits.
      if ('letterSpacing' in ctx) ctx.letterSpacing = `${sample.tracking * k}px`;
      ctx.fillText(String.fromCharCode(...sample.text), sample.x * k + dx, sample.baseline * k);
      if ('letterSpacing' in ctx) ctx.letterSpacing = '0px';
    } else if (candidate === 'B' || candidate === 'S') {
      // The font's own fixed-width digits cannot be reached by character; B leaves those samples out.
      if (sample.digits === 'tnum') continue;
      for (const [char, , x, y] of sample.glyphs) {
        if (candidate === 'S') ctx.fillText(String.fromCharCode(char), Math.floor(x * k + 0.5) + dx, Math.floor(y * k + 0.5));
        else ctx.fillText(String.fromCharCode(char), x * k + dx, y * k);
      }
    } else {
      const s = (sample.size * k) / font.unitsPerEm / 2;
      for (const [, glyph, x, y] of sample.glyphs) {
        const p = font.glyphs[String(glyph)]!.path;
        const ox = x * k + dx;
        const oy = y * k;
        ctx.beginPath();
        let i = 0;
        while (i < p.length) {
          switch (p[i]) {
            case 0:
              ctx.moveTo(ox + p[i + 1]! * s, oy - p[i + 2]! * s);
              i += 3;
              break;
            case 1:
              ctx.lineTo(ox + p[i + 1]! * s, oy - p[i + 2]! * s);
              i += 3;
              break;
            case 2:
              ctx.quadraticCurveTo(ox + p[i + 1]! * s, oy - p[i + 2]! * s, ox + p[i + 3]! * s, oy - p[i + 4]! * s);
              i += 5;
              break;
            default:
              ctx.closePath();
              i += 1;
          }
        }
        ctx.fill('nonzero');
      }
    }
  }
  return canvas;
}

/** What the platform itself reports, for the record: vertical metrics, and where it would put each character. */
function platformMetrics(card: Card): Record<string, unknown> {
  const ctx = document.createElement('canvas').getContext('2d')!;
  const out: Record<string, unknown> = { letterSpacingInCanvas: 'letterSpacing' in ctx, fontKerningInCanvas: 'fontKerning' in ctx };
  for (const font of card.fonts) {
    ctx.font = `${font.weight} 1000px "${family(font)}"`;
    const m = ctx.measureText('Hxg');
    out[`metrics.${font.name}`] = {
      platformAscent: m.fontBoundingBoxAscent,
      platformDescent: m.fontBoundingBoxDescent,
      fileAscent: (font.ascent * 1000) / font.unitsPerEm,
      fileDescent: (font.descent * 1000) / font.unitsPerEm,
    };
  }
  // Pen positions at scale 1: the platform's own (with its kerning) against the engine's, in device pixels.
  const deviations: Record<string, number> = {};
  for (const sample of card.samples) {
    if (sample.lanes || sample.digits !== 'normal') continue;
    const font = card.fonts[sample.font]!;
    ctx.font = `${font.weight} ${sample.size / 64}px "${family(font)}"`;
    let worst = 0;
    for (let i = 1; i <= sample.text.length; i++) {
      const platform = ctx.measureText(String.fromCharCode(...sample.text.slice(0, i))).width;
      // The engine's pen after i characters, without its tracking (the platform call has none either).
      const engine = i < sample.text.length
        ? (sample.glyphs[i]![2] - sample.x - i * sample.tracking) / 64
        : (sample.advance - sample.text.length * sample.tracking) / 64;
      worst = Math.max(worst, Math.abs(platform - engine));
    }
    deviations[sample.id] = Math.round(worst * 1000) / 1000;
  }
  out['penDeviation'] = deviations;
  return out;
}

async function bytes(url: string): Promise<ArrayBuffer> {
  const response = await fetch(url);
  if (!response.ok) throw new Error(`${url}: ${response.status}`);
  return response.arrayBuffer();
}

export async function start(): Promise<void> {
  const out = document.getElementById('out') as HTMLPreElement;
  try {
    const cardText = new TextDecoder().decode(await bytes('fixtures/textcard.json'));
    const card = JSON.parse(cardText) as Card;
    const files: ArrayBuffer[] = [];
    for (const font of card.fonts) {
      const data = await bytes(`fonts/${font.name}.ttf`);
      files.push(data);
      const face = new FontFace(family(font), data.slice(0), { weight: String(font.weight) });
      document.fonts.add(await face.load());
    }

    const metrics = platformMetrics(card);
    // The engine's font reader, running here in JavaScript, must write the same card as it did on the JVM.
    const here = textCardJson(new Int8Array(files[0]!), new Int8Array(files[1]!), new Int8Array(files[2]!));
    metrics['cardIdenticalToJvm'] = here === cardText;
    metrics['clockJitter'] = {
      normal: clockJitter(new Int8Array(files[0]!), 'normal'),
      cell: clockJitter(new Int8Array(files[0]!), 'cell'),
      tnum: clockJitter(new Int8Array(files[0]!), 'tnum'),
    };

    const images: Record<string, string> = {};
    const timings: Record<string, number> = {};
    for (const candidate of ['A', 'B', 'C', 'S'] as Candidate[]) {
      for (const scale of [0.8, 1.0, 1.5]) {
        const name = `${candidate}-${String(Math.round(scale * 100)).padStart(3, '0')}`;
        const canvas = draw(card, candidate, scale, false);
        images[name] = canvas.toDataURL('image/png');
        if (scale === 1.5) {
          const t0 = performance.now();
          for (let i = 0; i < 20; i++) draw(card, candidate, scale, false);
          timings[candidate] = Math.round(((performance.now() - t0) / 20) * 100) / 100;
        }
        if (candidate === 'C' && scale === 1.5) document.body.insertBefore(canvas, out);
      }
      images[`${candidate}-100-shift`] = draw(card, candidate, 1.0, true).toDataURL('image/png');
    }
    metrics['drawMsAtScale150'] = timings;

    // A font with the other outline format, whose three sets of vertical metrics differ.
    const otf = await bytes('fonts/SourceSans3-Regular.otf');
    document.fonts.add(await new FontFace('OD-SourceSans3', otf.slice(0)).load());
    const probe = document.createElement('canvas').getContext('2d')!;
    probe.font = '1000px "OD-SourceSans3"';
    const vm = probe.measureText('Hnnon');
    metrics['sourceSans3'] = {
      engine: describeFont(new Int8Array(otf)),
      platformAscent: vm.fontBoundingBoxAscent,
      platformDescent: vm.fontBoundingBoxDescent,
      widthOfHnnon: vm.width,
      widthFromTheFile: advanceSum(new Int8Array(otf), 'Hnnon'),
    };

    // The probes carry hhea 900/200/gap 50, typo 800/300/gap 100, win 1100/400; the second has the "use typo" flag set.
    const vertical: Record<string, unknown> = {};
    for (const name of ['MetricsProbe', 'MetricsProbeTypo']) {
      document.fonts.add(await new FontFace(`OD-${name}`, await bytes(`fonts/${name}.ttf`)).load());
      probe.font = `1000px "OD-${name}"`;
      const m = probe.measureText('Hxg');
      vertical[name] = { platformAscent: m.fontBoundingBoxAscent, platformDescent: m.fontBoundingBoxDescent };
    }
    metrics['verticalMetricsProbe'] = vertical;

    // Text the theme's font has no glyphs for. Recorded only: what does the browser do?
    const samples: [string, string][] = [
      ['chinese', '\u5BFC\u822A \u97F3\u4E50 \u8BBE\u7F6E'],
      ['arabic', '\u0627\u0644\u0645\u0644\u0627\u062D\u0629 \u0648\u0627\u0644\u0645\u0648\u0633\u064A\u0642\u0649'],
    ];
    const fb = document.createElement('canvas');
    fb.width = 900;
    fb.height = 70 * samples.length;
    const fctx = fb.getContext('2d', { willReadFrequently: true })!;
    fctx.fillStyle = '#000';
    fctx.fillRect(0, 0, fb.width, fb.height);
    fctx.fillStyle = '#fff';
    fctx.font = `400 40px "${family(card.fonts[1]!)}"`;
    const fallback: Record<string, unknown> = {};
    samples.forEach(([name, text], i) => {
      fctx.fillText(text, 10, 50 + 70 * i);
      const data = fctx.getImageData(0, 70 * i, 900, 70).data;
      let ink = 0;
      for (let p = 0; p < data.length; p += 4) if (data[p]! > 127) ink++;
      fallback[name] = {
        missingInThemeFont: missingGlyphs(new Int8Array(files[1]!), text),
        characters: text.replace(/ /g, '').length,
        widthPx: Math.round(fctx.measureText(text).width * 100) / 100,
        inkPixels: ink,
      };
    });
    metrics['fallback'] = fallback;
    images['fallback'] = fb.toDataURL('image/png');
    metrics['userAgent'] = navigator.userAgent;
    window.odText = { images, metrics };
    out.textContent = JSON.stringify(metrics, null, 2);
  } catch (e) {
    window.odError = String(e);
    out.textContent = `FAILED: ${String(e)}`;
  }
}
