// Node.js entry: the same bench without a page. Not a budgeted platform; useful as a quick check.
import { readFileSync } from 'node:fs';
import { runBench } from './bench';

const dir = process.argv[2] ?? '../fixtures';
const quick = process.argv[3] === 'quick';
const fixtures: Record<string, string> = {};
for (const name of ['F20', 'F500', 'F2000']) fixtures[name] = readFileSync(`${dir}/${name}.json`, 'utf8');
console.log(`platform: Node.js ${process.version} ${process.arch}`);
const results = await runBench(fixtures, quick, () => {});
for (const [key, value] of Object.entries(results)) console.log(`${key}: ${value}`);
