import { defineConfig } from "@playwright/test";

// Browser test: a real Chromium drives the built screen against the real bot (CORS included). Started by scripts/e2e.sh,
// which sets E2E_UI_URL, E2E_API_TOKEN and E2E_MFA_SECRET. Not part of `npm test`.
export default defineConfig({
  testDir: "browser",
  timeout: 90_000,
  workers: 1,
  retries: 0,
  reporter: [["list"]],
  use: {
    baseURL: process.env.E2E_UI_URL,
    browserName: "chromium",
    screenshot: "only-on-failure",
    trace: "off",
  },
  outputDir: "test-results",
});
