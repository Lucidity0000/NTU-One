import { defineConfig } from '@playwright/test'
import { existsSync } from 'node:fs'
const baseURL = process.env.TEST_URL || 'http://127.0.0.1:4173'
const browserName = process.env.TEST_BROWSER || 'chromium'
const executablePath =
  browserName !== 'chromium'
    ? undefined
    : process.env.CHROMIUM_PATH || (existsSync('/usr/bin/chromium') ? '/usr/bin/chromium' : undefined)
export default defineConfig({
  testDir: './tests',
  testMatch: '**/*.spec.mjs',
  fullyParallel: true,
  workers: 2,
  timeout: 45000,
  expect: { timeout: 6000 },
  reporter: 'list',
  use: {
    baseURL,
    browserName,
    viewport: { width: 1366, height: 865 },
    timezoneId: 'America/Los_Angeles',
    actionTimeout: 8500,
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    launchOptions: { executablePath },
  },
  webServer: process.env.TEST_URL
    ? undefined
    : {
        command: 'node server/start.mjs',
        env: { PORT: '4173', HOST: '127.0.0.1', COOL_CLIENT_ID: '', COOL_CLIENT_SECRET: '' },
        url: baseURL,
        reuseExistingServer: false,
        timeout: 15000,
      },
})
