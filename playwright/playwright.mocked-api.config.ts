import { defineConfig, devices } from "@playwright/test";

/**
 * Mocked-API Playwright project for permission/route tests.
 *
 * Runs Coral's `dev-without-api` dev server and mocks `/api/getAuth` per test,
 * so no Klaw backend, database or Docker setup is needed — locally or in CI.
 *
 * Isolation guarantee: VITE_PROXY_TARGET points at a dead port, so any /api
 * request that is NOT explicitly mocked fails closed and can never reach a
 * locally running Klaw instance (e.g. one on localhost:9097).
 */
const baseUrl = process.env.MOCKED_BASE_URL || "http://127.0.0.1:5173";

export default defineConfig({
  testDir: "./tests-mocked-api",
  /* Run tests in files in parallel */
  fullyParallel: true,
  /* Fail the build on CI if you accidentally left test.only in the source code. */
  forbidOnly: !!process.env.CI,
  /* Retry on CI only */
  retries: process.env.CI ? 2 : 0,
  /* Opt out of parallel tests on CI. */
  workers: process.env.CI ? 1 : undefined,
  // always produce the HTML report too, so the CI artifact upload has files
  reporter: [
    ["list"],
    ["html", { open: "never", outputFolder: "playwright-report-mocked-api" }],
  ],
  use: {
    baseURL: baseUrl,
    trace: "on-first-retry",
  },
  projects: [
    {
      name: "chromium",
      use: { ...devices["Desktop Chrome"] },
    },
  ],
  webServer: {
    // Bind explicitly to 127.0.0.1: on macOS `localhost` can resolve to ::1
    // while Playwright polls the webServer url over IPv4, which would hang.
    // --strictPort makes a busy port fail loudly instead of silently moving.
    command:
      "pnpm --dir ../coral exec vite --host 127.0.0.1 --port 5173 --strictPort",
    url: baseUrl,
    reuseExistingServer: !process.env.CI,
    timeout: 120_000,
    // Playwright swallows webServer output unless piped — without this you
    // only see the "$ <command>" line and no Vite logs.
    stdout: "pipe",
    stderr: "pipe",
    env: {
      // Dead port on purpose: unmocked /api calls must fail fast and never
      // hit a real Klaw that might be running on localhost:9097.
      VITE_PROXY_TARGET: "http://127.0.0.1:9",
    },
  },
});
