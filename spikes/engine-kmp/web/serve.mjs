// A static server for the measurement page, on the local machine only.
// The two isolation headers give browsers a finer clock (5 to 20 microseconds instead of 0.1 to 1 ms).
import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';
import { extname, join, normalize, resolve } from 'node:path';

const web = resolve(import.meta.dirname);
const fixtures = resolve(web, '../fixtures');
const fonts = resolve(web, '../fonts');
const types = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.json': 'application/json', '.map': 'application/json', '.ttf': 'font/ttf', '.otf': 'font/otf' };

export function serve(port = 0, isolated = true) {
  const server = createServer(async (request, response) => {
    try {
      const path = decodeURIComponent(new URL(request.url, 'http://localhost').pathname);
      const shared = path.startsWith('/fixtures/') ? fixtures : path.startsWith('/fonts/') ? fonts : null;
      const base = shared ?? web;
      const relative = normalize(shared ? path.slice(path.indexOf('/', 1) + 1) : path === '/' ? 'index.html' : path.slice(1));
      const file = join(base, relative);
      if (!file.startsWith(base)) throw new Error('outside the served folders');
      const body = await readFile(file);
      const headers = { 'Content-Type': types[extname(file)] ?? 'application/octet-stream', 'Cache-Control': 'no-store' };
      if (isolated) {
        headers['Cross-Origin-Opener-Policy'] = 'same-origin';
        headers['Cross-Origin-Embedder-Policy'] = 'require-corp';
      }
      response.writeHead(200, headers);
      response.end(body);
    } catch {
      response.writeHead(404);
      response.end('not found');
    }
  });
  return new Promise((done) => server.listen(port, '127.0.0.1', () => done({ server, port: server.address().port })));
}

if (process.argv[1] && resolve(process.argv[1]) === resolve(import.meta.filename)) {
  const { port } = await serve(Number(process.argv[2] ?? 8732));
  console.log(`http://127.0.0.1:${port}/index.html?bench=quick`);
}
