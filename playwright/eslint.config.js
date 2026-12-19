import { defineConfig, globalIgnores } from "eslint/config";

// Flat config for ESLint 9 (the legacy .eslintrc.cjs is ignored by v9).
// Mirrors coral/eslint.config.js.
export default defineConfig([
  globalIgnores([
    "node_modules/",
    "test-results/",
    "playwright-report/",
    "playwright-report-mocked/",
    "playwright-report-mocked-api/",
  ]),
]);
