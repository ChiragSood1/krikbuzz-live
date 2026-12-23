import { defineConfig } from '@playwright/test'

export default defineConfig({
  testDir: './tests',
  use: {
    baseURL: process.env.BASE_URL ?? 'http://127.0.0.1:8080',
    channel: process.env.CHROME_CHANNEL,
    viewport: { width: 360, height: 800 },
  },
})
