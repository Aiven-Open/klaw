# Playwright tests

This package holds Klaw's Playwright UI tests in two suites, distinguished by
backend mode:

- `tests/` — true e2e tests against a real running Klaw instance
  (`pnpm test-local`, workflow [end-to-end-tests.yaml](../.github/workflows/end-to-end-tests.yaml))
- `tests-mocked-api/` — fast Coral UI tests with a mocked API: Coral's
  `vite` dev server runs while `/api/**` is intercepted via `page.route`
  (config `playwright.mocked-api.config.ts`, `pnpm test-mocked-api`,
  workflow [permission-playwright-tests.yaml](../.github/workflows/permission-playwright-tests.yaml)).
  `VITE_PROXY_TARGET` points at a dead port so unmocked API calls fail closed
  and can never reach a real local Klaw.

This is a work in progress, so a documentation will follow!

Most importantly, we need to make sure that the tests run on a Klaw instance with a clean and reproducible database which they don't at the moment.

## Current state

- to run e2e tests on a local machine, use `pnpm test-local`
  - Please note that the tests are a proof-of-concept right now. We won't tackle adding tests before we have the setup of everything figured out, for example how to add consistent test data etc.
- to run e2e tests in development mode, use `pnpm test-local --ui`
- to run the mocked-API UI tests, use `pnpm test-mocked-api`
- scripts with a `__` as prefixed are meant to be used internally
