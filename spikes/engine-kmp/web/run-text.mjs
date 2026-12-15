// Spike 0.3: draws the text test card in each browser engine and saves the pictures and the platform's own figures.
//   node run-text.mjs [chrome,firefox,webkit]
import { chromium, firefox, webkit } from 'playwright';
import { mkdirSync, writeFileSync } from 'node:fs';
import { serve } from './serve.mjs';

const wanted = (process.argv[2] ?? 'chrome,firefox,webkit').split(',');
const launchers = {
  chrome: () => chromium.launch({ channel: 'chrome' }),
  edge: () => chromium.launch({ channel: 'msedge' }),
  firefox: () => firefox.launch(),
  webkit: () => webkit.launch(),
};
const { server, port } = await serve(0, true);

for (const name of wanted) {
  const browser = await launchers[name]();
  try {
    const context = await browser.newContext({ viewport: { width: 1900, height: 900 }, deviceScaleFactor: 1 });
    const page = await context.newPage();
    await page.goto(`http://127.0.0.1:${port}/text.html`);
    await page.waitForFunction(() => window.odText || window.odError, null, { timeout: 120000 });
    const error = await page.evaluate(() => window.odError);
    if (error) throw new Error(error);
    const { images, metrics } = await page.evaluate(() => window.odText);
    const dir = `results/text/${name}`;
    mkdirSync(dir, { recursive: true });
    for (const [image, url] of Object.entries(images)) writeFileSync(`${dir}/${image}.png`, Buffer.from(url.split(',')[1], 'base64'));
    metrics.version = browser.version();
    writeFileSync(`${dir}/metrics.json`, JSON.stringify(metrics, null, 2) + '\n');
    console.log(`${name} ${browser.version()}: ${Object.keys(images).length} pictures; card identical to the JVM's: ${metrics.cardIdenticalToJvm}; jitter ${JSON.stringify(metrics.clockJitter)}`);
  } catch (e) {
    console.log(`${name}: FAILED ${e}`);
  } finally {
    await browser.close();
  }
}
server.close();
