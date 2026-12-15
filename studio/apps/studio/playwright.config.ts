import { defineConfig } from '@playwright/test'

/** The browsers that are installed anyway are good enough: nothing is downloaded. `STUDIO_BROWSER=msedge` takes Edge. */
export default defineConfig({
  testDir: 'e2e',
  outputDir: 'node_modules/.e2e',
  fullyParallel: true,
  reporter: [['list']],
  use: {
    baseURL: 'http://localhost:5176',
    channel: process.env['STUDIO_BROWSER'] ?? 'chrome',
    viewport: { width: 1600, height: 940 },
    actionTimeout: 5000,
  },
  // The built Studio is tested, not the development server.
  webServer: { command: 'npx vite preview --port 5176', url: 'http://localhost:5176', reuseExistingServer: false },
})
