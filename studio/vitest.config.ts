import { defineConfig } from 'vitest/config'

/**
 * Unit tests only. The tests under `e2e` need a browser and run with `npm run e2e`.
 * Some take every module of every theme apart, which lasts longer than the usual five seconds on GitHub's machines.
 */
export default defineConfig({ test: { include: ['packages/*/test/**/*.test.ts'], testTimeout: 60_000 } })
