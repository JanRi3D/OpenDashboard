// Browser entry: draws F20 for the start-up measurement, then runs the bench if the address asks for it.
import { runBench, type Results } from './bench';
import { paint } from './painter';
import { ThemeEngine } from './wrapper';

declare global {
  interface Window {
    odStart?: Results;
    odResults?: Results;
    odError?: string;
  }
}

async function text(url: string): Promise<string> {
  const response = await fetch(url);
  if (!response.ok) throw new Error(`${url}: ${response.status}`);
  return response.text();
}

export async function start(pageStart: number): Promise<void> {
  const out = document.getElementById('out') as HTMLPreElement;
  const log = (line: string): void => {
    out.textContent += line + '\n';
  };
  try {
    const imported = performance.now();
    const f20 = await text('fixtures/F20.json');
    const fetched = performance.now();

    const canvas = document.getElementById('view') as HTMLCanvasElement;
    const scale = canvas.width / 1920;
    const engine = new ThemeEngine();
    engine.loadTheme(f20);
    engine.setViewport(1920, canvas.height / scale);
    engine.setData('time.hhmm', '12:47');
    engine.setData('media.title', 'Night Drive');
    engine.setData('vehicle.speed', 88);
    engine.setData('vehicle.range', 412);
    engine.setData('climate.temp', 21.5);
    const frame = engine.produceFrame();
    const framed = performance.now();
    paint(canvas.getContext('2d')!, frame, scale);
    const painted = performance.now();

    window.odStart = {
      'start.moduleLoaded': imported - pageStart,
      'start.fixtureFetched': fetched - imported,
      'start.themeToFrame': framed - fetched,
      'start.paint': painted - framed,
      'start.sincePageStart': painted,
      crossOriginIsolated: String(globalThis.crossOriginIsolated),
      userAgent: navigator.userAgent,
    };
    log(`first frame of F20: ${(framed - fetched).toFixed(2)} ms from theme text to display list, ${(painted - framed).toFixed(2)} ms to paint`);

    const mode = new URLSearchParams(location.search).get('bench');
    if (mode === 'full' || mode === 'quick') {
      log('measuring…');
      const fixtures = { F20: f20, F500: await text('fixtures/F500.json'), F2000: await text('fixtures/F2000.json') };
      // Let the first paint reach the screen before the page is busy.
      await new Promise((resolve) => setTimeout(resolve, 50));
      window.odResults = await runBench(fixtures, mode === 'quick', log);
      log('DONE');
    }
  } catch (e) {
    window.odError = String(e);
    log(`FAILED: ${String(e)}`);
  }
}
