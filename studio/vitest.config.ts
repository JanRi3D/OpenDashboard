import { defineConfig } from 'vitest/config'

/** Unit tests only. The tests under `e2e` need a browser and run with `npm run e2e`. */
export default defineConfig({ test: { include: ['packages/*/test/**/*.test.ts'] } })
