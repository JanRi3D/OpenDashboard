// Bundles the page and reports sizes. Run the Gradle task compileProductionLibraryKotlinJs first.
import { build } from 'esbuild';
import { brotliCompressSync, gzipSync } from 'node:zlib';
import { readFileSync, writeFileSync } from 'node:fs';

const lib = '../engine/build/dist/js/productionLibrary';
const common = { bundle: true, format: 'esm', minify: true, legalComments: 'none', logLevel: 'warning' };

await build({ ...common, entryPoints: ['src/main.ts'], outfile: 'dist/app.js', platform: 'browser', target: 'es2020', sourcemap: true });
await build({ ...common, entryPoints: ['src/text.ts'], outfile: 'dist/text.js', platform: 'browser', target: 'es2020', sourcemap: true });
await build({ ...common, entryPoints: ['src/minimal.ts'], outfile: 'dist/minimal.js', platform: 'browser', target: 'es2020' });
await build({ ...common, entryPoints: ['src/engine-only.ts'], outfile: 'dist/engine-only.js', platform: 'browser', target: 'es2020' });
await build({ ...common, entryPoints: ['src/node.ts'], outfile: 'dist/bench-node.mjs', platform: 'node', target: 'node22', minify: false });

function sizes(label, ...files) {
  const data = Buffer.concat(files.map((f) => readFileSync(f)));
  return { what: label, raw: data.length, gzip: gzipSync(data, { level: 9 }).length, brotli: brotliCompressSync(data).length };
}

const report = [
  sizes('Kotlin output as built (engine + standard library, not minified)', `${lib}/engine-kmp-engine.mjs`, `${lib}/kotlin-kotlin-stdlib.mjs`),
  sizes('Engine alone, every export kept, minified bundle', 'dist/engine-only.js'),
  sizes('Minimal consumer: wrapper + first frame, minified bundle', 'dist/minimal.js'),
  sizes('Measurement page: wrapper + painter + bench, minified bundle', 'dist/app.js'),
];
console.table(report);
writeFileSync('dist/sizes.json', JSON.stringify(report, null, 2) + '\n');
