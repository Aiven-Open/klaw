import { test, expect, Page } from "@playwright/test";
// Single source of truth for the permission flags: the keys of
// PERMISSION_TYPE_MAPPING are exactly the `Permission` union, which tsc checks
// against the backend-generated AuthenticationInfo and the jest test checks
// against the backend PermissionType enum (see coral/src/domain/auth-user/).
import { PERMISSION_TYPE_MAPPING } from "../../coral/src/domain/auth-user/permission-type-mapping";
// Guarded routes and gated nav items as data: router.tsx spreads GUARDED_ROUTES
// into createPrivateRoute and MainNavigation renders GUARDED_NAV_ITEMS. The
// tests below are generated from these lists — one Authorized/NotAuthorized
// pair per entry — so a guarded route or nav item can never exist without a
// test. (Coral-side, guarded-routes.test.ts asserts the router consumes them.)
import {
  GUARDED_NAV_ITEMS,
  GUARDED_ROUTES,
} from "../../coral/src/services/router-utils/guarded-routes";

// `/api/getAuth` is mocked per test with a different permission matrix; every
// other `/api/**` call is aborted.
type PermissionKey = keyof typeof PERMISSION_TYPE_MAPPING;
const ALL_PERMISSIONS = Object.keys(PERMISSION_TYPE_MAPPING) as PermissionKey[];

// Mocking helpers
function authPayload(userrole: string, authorized: PermissionKey[] = []) {
  const flags = Object.fromEntries(
    ALL_PERMISSIONS.map((key) => [
      key,
      authorized.includes(key) ? "Authorized" : "NotAuthorized",
    ]),
  );
  return {
    username: "testuser",
    userrole,
    teamname: "testteam",
    teamId: "1",
    canSwitchTeams: "false",
    myteamtopics: "0",
    myOrgTopics: "0",
    ...flags,
  };
}

async function mockAuth(
  page: Page,
  userrole: string,
  authorized: PermissionKey[] = [],
) {
  // Playwright matches routes in reverse registration order, so register the
  // catch-all FIRST and the specific /getAuth mock LAST (highest priority).
  await page.route("**/api/**", (route) => route.abort());
  await page.route("**/api/getAuth", (route) =>
    route.fulfill({
      status: 200,
      contentType: "application/json",
      body: JSON.stringify(authPayload(userrole, authorized)),
    }),
  );
  // The dev server proxies /assets/images/ to the dead proxy target, which
  // would log ECONNREFUSED noise for the favicon on every page load.
  await page.route("**/assets/images/favicon.png", (route) =>
    route.fulfill({ status: 204 }),
  );
}

function escapeRegExp(value: string): string {
  return value.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}

// ---------------------------------------------------------------------------
// Meta-tests: the guarantees that no permission-gated UI can be untested
// ---------------------------------------------------------------------------

test("meta: guarded routes and nav items exist (each has generated tests below)", () => {
  expect(GUARDED_ROUTES.length).toBeGreaterThan(0);
  expect(GUARDED_NAV_ITEMS.length).toBeGreaterThan(0);
});

// ---------------------------------------------------------------------------
// Nav guards (generated from GUARDED_NAV_ITEMS in coral)
// ---------------------------------------------------------------------------

for (const item of GUARDED_NAV_ITEMS) {
  test(`nav shows "${item.linkText}" when ${item.permission} is Authorized`, async ({
    page,
  }) => {
    await mockAuth(page, "USER", [item.permission]);
    await page.goto("/");

    await expect(page.getByRole("link", { name: item.linkText })).toBeVisible();
  });

  test(`nav hides "${item.linkText}" when ${item.permission} is NotAuthorized`, async ({
    page,
  }) => {
    // no permissions at all: must not include item.permission itself
    await mockAuth(page, "USER", []);
    await page.goto("/");

    await expect(page.getByRole("link", { name: item.linkText })).toHaveCount(
      0,
    );
  });
}

test("superadmin sees Synchronize but none of the gated nav entries", async ({
  page,
}) => {
  await mockAuth(page, "SUPERADMIN", []);
  await page.goto("/");

  // "Synchronize" is a submenu trigger button, not a link
  await expect(page.getByRole("button", { name: "Synchronize" })).toBeVisible();
  for (const item of GUARDED_NAV_ITEMS) {
    await expect(page.getByRole("link", { name: item.linkText })).toHaveCount(
      0,
    );
  }
});

// ---------------------------------------------------------------------------
// Route guards (generated from GUARDED_ROUTES in coral)
// ---------------------------------------------------------------------------

for (const route of GUARDED_ROUTES) {
  test(`${route.path} renders when ${route.permission} is Authorized`, async ({
    page,
  }) => {
    await mockAuth(page, "ADMIN", [route.permission]);
    await page.goto(route.path);

    // Some guarded routes redirect to a default tab (e.g. /approvals ->
    // /approvals/topics), so allow subpaths after the guarded path.
    await expect(page).toHaveURL(
      new RegExp(`${escapeRegExp(route.path)}(/|$)`),
    );
  });

  test(`${route.path} redirects to ${route.redirectUnauthorized} when ${route.permission} is NotAuthorized`, async ({
    page,
  }) => {
    // no permissions at all: must not include route.permission itself
    await mockAuth(page, "USER", []);
    await page.goto(route.path);

    await expect(page).toHaveURL(
      new RegExp(`${escapeRegExp(route.redirectUnauthorized)}/?$`),
    );
  });
}
