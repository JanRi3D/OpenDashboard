// Runs the measurement page in each browser engine and collects the results.
//   node run-browsers.mjs [quick|full] [chrome,edge,firefox,webkit]
import { chromium, firefox, webkit } from 'playwright';
import { mkdirSync, writeFileSync } from 'node:fs';
import { serve } from './serve.mjs';

const mode = process.argv[2] ?? 'full';
const wanted = (process.argv[3] ?? 'chrome,edge,firefox,webkit').split(',');
const launchers = {
  chrome: () => chromium.launch({ channel: 'chrome' }),
  edge: () => chromium.launch({ channel: 'msedge' }),
  firefox: () => firefox.launch(),
  webkit: () => webkit.launch(),
};

const median = (values) => [...values].sort((a, b) => a - b)[Math.floor(values.length / 2)];
const { server, port } = await serve(0, true);
const url = `http://127.0.0.1:${port}/index.html`;
mkdirSync('results', { recursive: true });
const all = {};

for (const name of wanted) {
  let browser;
  try {
    browser = await launchers[name]();
  } catch (e) {
    all[name] = { error: String(e).split('\n')[0] };
    console.log(`${name}: not available (${all[name].error})`);
    continue;
  }
  const version = browser.version();
  try {
    // Start-up: seven fresh contexts, nothing cached, median of each part.
    const starts = [];
    for (let i = 0; i < 7; i++) {
      const context = await browser.newContext({ viewport: { width: 1280, height: 800 } });
      const page = await context.newPage();
      await page.goto(`${url}?bench=none`);
      await page.waitForFunction(() => window.odStart || window.odError, null, { timeout: 30000 });
      const error = await page.evaluate(() => window.odError);
      if (error) throw new Error(error);
      starts.push(await page.evaluate(() => window.odStart));
      if (i === 0) await page.locator('#view').screenshot({ path: `results/F20-${name}.png` });
      await context.close();
    }
    const start = {};
    for (const key of Object.keys(starts[0])) {
      start[key] = typeof starts[0][key] === 'number' ? Math.round(median(starts.map((s) => s[key])) * 100) / 100 : starts[0][key];
    }

    const context = await browser.newContext({ viewport: { width: 1280, height: 800 } });
    const page = await context.newPage();
    await page.goto(`${url}?bench=${mode}`);
    await page.waitForFunction(() => window.odResults || window.odError, null, { timeout: 600000 });
    const error = await page.evaluate(() => window.odError);
    if (error) throw new Error(error);
    const results = await page.evaluate(() => window.odResults);
    await context.close();
    all[name] = { version, ...start, ...results };
    console.log(`${name} ${version}: full.F500 median ${results['full.F500.median']} ms, hash.F500 ${String(results['hash.F500']).slice(0, 16)}…, start ${start['start.themeToFrame']} ms`);
  } catch (e) {
    all[name] = { version, error: String(e) };
    console.log(`${name} ${version}: FAILED ${e}`);
  } finally {
    await browser.close();
  }
}

server.close();
writeFileSync(`results/browsers-${mode}.json`, JSON.stringify(all, null, 2) + '\n');
console.log(`written to results/browsers-${mode}.json`);
