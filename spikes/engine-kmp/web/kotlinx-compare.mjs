// Run after building the engine with -PwithKotlinx=true: size and speed of the library's JSON reader in JavaScript.
import { build } from 'esbuild';
import { brotliCompressSync, gzipSync } from 'node:zlib';
import { readFileSync } from 'node:fs';

await build({ bundle: true, format: 'esm', minify: true, legalComments: 'none', logLevel: 'warning', entryPoints: ['src/engine-only.ts'], outfile: 'dist/engine-with-kotlinx.js', platform: 'browser', target: 'es2020' });
const data = readFileSync('dist/engine-with-kotlinx.js');
console.log(`engine + kotlinx.serialization JSON, minified: raw ${data.length}, gzip ${gzipSync(data, { level: 9 }).length}, brotli ${brotliCompressSync(data).length}`);

const lib = await import('./dist/engine-with-kotlinx.js');
for (const name of ['F500', 'F2000']) {
  const json = readFileSync(`../fixtures/${name}.json`, 'utf8');
  const time = (fn) => {
    for (let i = 0; i < 30; i++) fn();
    const samples = [];
    for (let i = 0; i < 200; i++) {
      const t0 = performance.now();
      fn();
      samples.push(performance.now() - t0);
    }
    return samples.sort((a, b) => a - b)[100].toFixed(3);
  };
  console.log(`${name}: values ${lib.jsonValueCount(json)} / ${lib.jsonValueCountKotlinx(json)}; hand-written ${time(() => lib.jsonValueCount(json))} ms, kotlinx ${time(() => lib.jsonValueCountKotlinx(json))} ms, JSON.parse ${time(() => JSON.parse(json))} ms`);
}
