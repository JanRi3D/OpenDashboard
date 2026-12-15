// The measurement run for browsers and Node.js. Mirrors Bench.kt step by step.
import {
  Engine,
  applySampleData,
  conformanceApply,
  conformanceSteps,
  jsonValueCount,
  syntheticFrame,
  workWithDouble,
  workWithLong,
} from '../../engine/build/dist/js/productionLibrary/engine-kmp-engine.mjs';

export type Results = Record<string, string | number>;

const WARMUP = 200;
const RUNS = 1000;
const BATCH = 100;

async function sha256(bytes: Uint8Array<ArrayBuffer>): Promise<string> {
  const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', bytes));
  return Array.from(digest, (b) => b.toString(16).padStart(2, '0')).join('');
}

/** SHA-256 over every frame of the conformance run: the integers little-endian, then the strings as UTF-8. */
export async function conformanceHash(json: string): Promise<string> {
  if (new Uint8Array(new Int32Array([1]).buffer)[0] !== 1) throw new Error('this harness assumes a little-endian machine');
  const engine = new Engine();
  const error = engine.loadTheme(json);
  if (error !== '') throw new Error(error);
  const parts: Uint8Array[] = [];
  const encoder = new TextEncoder();
  for (let step = 0; step < conformanceSteps(); step++) {
    conformanceApply(engine, step);
    const frame = engine.frame();
    const flat = frame.flat();
    parts.push(new Uint8Array(flat.buffer, flat.byteOffset, flat.byteLength).slice());
    parts.push(encoder.encode(frame.strings()));
  }
  const all = new Uint8Array(parts.reduce((n, p) => n + p.length, 0));
  let at = 0;
  for (const p of parts) {
    all.set(p, at);
    at += p.length;
  }
  return sha256(all);
}

function round(v: number): number {
  return Math.round(v * 10000) / 10000;
}

/** The smallest step the clock shows. Browsers make it coarse on purpose. */
function timerResolution(): number {
  let smallest = Infinity;
  let last = performance.now();
  for (let i = 0; i < 200000; i++) {
    const now = performance.now();
    if (now !== last) {
      smallest = Math.min(smallest, now - last);
      last = now;
    }
  }
  return smallest;
}

interface Timing {
  /** Median of the batch means, in ms per run. This is the budgeted figure. */
  median: number;
  /** The slowest batch's mean. */
  worstBatch: number;
  /** Per-run 95th percentile. Only meaningful where the clock is fine enough. */
  p95: number;
}

/** Runs fn warm-up + runs times; times batches of 100 runs, and every run on its own as well. */
function time(fn: (i: number) => void, warmup: number, runs: number): Timing {
  for (let i = 0; i < warmup; i++) fn(i);
  const batches: number[] = [];
  const single: number[] = [];
  for (let b = 0; b < runs / BATCH; b++) {
    const start = performance.now();
    for (let i = 0; i < BATCH; i++) {
      const t0 = performance.now();
      fn(warmup + b * BATCH + i);
      single.push(performance.now() - t0);
    }
    batches.push((performance.now() - start) / BATCH);
  }
  batches.sort((x, y) => x - y);
  single.sort((x, y) => x - y);
  return {
    median: round(batches[Math.floor(batches.length / 2)]!),
    worstBatch: round(batches[batches.length - 1]!),
    p95: round(single[Math.floor(single.length * 0.95)]!),
  };
}

/** The first key whose change between a and b does, or does not, make the layout run again. */
function pickKey(engine: Engine, first: number, a: number, b: number, wantLayout: boolean): string {
  for (let i = first; i < first + 10; i++) {
    const key = `k${i}`;
    engine.setNumber(key, a);
    engine.frame();
    const layouts = engine.layoutRuns;
    const emits = engine.layerEmits;
    engine.setNumber(key, b);
    engine.frame();
    if (engine.layerEmits > emits && engine.layoutRuns > layouts === wantLayout) return key;
  }
  return `k${first}`;
}

function put(results: Results, key: string, t: Timing): void {
  results[`${key}.median`] = t.median;
  results[`${key}.worstBatch`] = t.worstBatch;
  results[`${key}.p95`] = t.p95;
}

export async function runBench(fixtures: Record<string, string>, quick: boolean, log: (line: string) => void): Promise<Results> {
  const results: Results = {};
  const warmup = quick ? 20 : WARMUP;
  const runs = quick ? 100 : RUNS;
  let sink = 0;

  results['timer.resolution'] = round(timerResolution());
  log(`timer resolution: ${results['timer.resolution']} ms`);

  for (const [name, json] of Object.entries(fixtures)) {
    results[`hash.${name}`] = await conformanceHash(json);
    log(`hash.${name}: ${results[`hash.${name}`]}`);
  }

  for (const [name, json] of Object.entries(fixtures)) {
    const engine = new Engine();
    engine.loadTheme(json);
    applySampleData(engine, 0);
    engine.setViewport(1920, 720);
    let frame = engine.frame();
    results[`info.${name}`] = `${engine.nodeCount} nodes, ${frame.layerCount} layers, ${frame.flat().length} integers in the display list`;

    // Full layout and emission: every run changes the viewport, so nothing can be reused.
    const full = time((i) => {
      engine.setViewport(i % 2 === 0 ? 1919 : 1920, 720);
      frame = engine.frame();
      sink += frame.layerOps(frame.layerCount - 1).length;
    }, warmup, runs);
    put(results, `full.${name}`, full);
    log(`full.${name}: median ${full.median} ms, worst batch ${full.worstBatch} ms, p95 ${full.p95} ms`);

    if (name === 'F20') continue;

    engine.setViewport(1920, 720);
    engine.frame();
    // Which keys behave as needed depends on the fixture, so they are found by trying.
    const sameKey = pickKey(engine, 0, 123, 456, false);
    const widthKey = pickKey(engine, 10, 111.1, 888.8, true);
    results[`update.keys.${name}`] = `${sameKey} keeps its width, ${widthKey} changes it`;
    let layouts = engine.layoutRuns;
    let emits = engine.layerEmits;
    const same = time((i) => {
      engine.setNumber(sameKey, i % 2 === 0 ? 123 : 456);
      sink += engine.frame().layerCount;
    }, warmup, runs);
    put(results, `update.sameWidth.${name}`, same);
    results[`update.sameWidth.${name}.layouts`] = round((engine.layoutRuns - layouts) / (warmup + runs));
    results[`update.sameWidth.${name}.layers`] = round((engine.layerEmits - emits) / (warmup + runs));
    log(`update.sameWidth.${name}: median ${same.median} ms`);

    layouts = engine.layoutRuns;
    emits = engine.layerEmits;
    const wider = time((i) => {
      engine.setNumber(widthKey, i % 2 === 0 ? 111.1 : 888.8);
      sink += engine.frame().layerCount;
    }, warmup, runs);
    put(results, `update.newWidth.${name}`, wider);
    results[`update.newWidth.${name}.layouts`] = round((engine.layoutRuns - layouts) / (warmup + runs));
    results[`update.newWidth.${name}.layers`] = round((engine.layerEmits - emits) / (warmup + runs));
    log(`update.newWidth.${name}: median ${wider.median} ms`);

    // Reading the document: the hand-written Kotlin reader, the browser's own, and the whole theme load.
    put(results, `json.handwritten.${name}`, time(() => { sink += jsonValueCount(json); }, 10, 100));
    put(results, `json.native.${name}`, time(() => { sink += Object.keys(JSON.parse(json) as object).length; }, 10, 100));
    put(results, `load.${name}`, time(() => {
      const e = new Engine();
      e.loadTheme(json);
      sink += e.nodeCount;
    }, 10, 100));
    log(`load.${name}: median ${results[`load.${name}.median`]} ms`);
  }

  // Boundary: handing a display list of 5,000 operations to the page, and reading every integer once.
  const big = syntheticFrame(5000);
  put(results, 'boundary.typedArray', time(() => {
    const ops = big.layerOps(0);
    let sum = 0;
    for (let i = 0; i < ops.length; i++) sum += ops[i]!;
    sink += sum & 1;
  }, 20, 200));
  put(results, 'boundary.json', time(() => {
    const parsed = JSON.parse(big.toJson()) as { layers: { ops: number[] }[] };
    const ops = parsed.layers[0]!.ops;
    let sum = 0;
    for (let i = 0; i < ops.length; i++) sum += ops[i]!;
    sink += sum & 1;
  }, 20, 200));
  log(`boundary: typed array ${results['boundary.typedArray.median']} ms, JSON ${results['boundary.json.median']} ms`);

  // 64-bit integers against 64-bit floating point, same arithmetic.
  let a = 0;
  let b = 0;
  put(results, 'arith.long', time(() => { a = workWithLong(200000); }, 5, 100));
  put(results, 'arith.double', time(() => { b = workWithDouble(200000); }, 5, 100));
  results['arith.sameResult'] = a === b ? 'yes' : `NO: ${a} and ${b}`;
  log(`arith: long ${results['arith.long.median']} ms, double ${results['arith.double.median']} ms, same result: ${results['arith.sameResult']}`);

  results['sink'] = sink;
  return results;
}
