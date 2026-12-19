import { Routes } from "src/services/router-utils/types";

/**
 * Single source of truth for permission-guarded routes.
 *
 * `router.tsx` spreads this list into `createPrivateRoute(...)` (attaching
 * the page `element` there), and the Playwright permission tests
 * (playwright/tests-mocked-api/permissions.spec.ts) import it to generate one
 * Authorized/NotAuthorized test pair per entry — so a guarded route can never
 * exist without a test. Keep this file free of JSX/React imports so the
 * playwright package can import it.
 */
const GUARDED_ROUTES = [
  {
    path: Routes.TOPICS,
    permission: "viewTopics",
    redirectUnauthorized: Routes.DASHBOARD,
    redirectLabel: "Dashboard",
  },
  {
    path: Routes.CONNECTORS,
    permission: "viewKafkaConnect",
    redirectUnauthorized: Routes.DASHBOARD,
    redirectLabel: "Dashboard",
  },
  {
    path: Routes.ADD_CLUSTER,
    permission: "addDeleteEditClusters",
    redirectUnauthorized: Routes.CLUSTERS,
    redirectLabel: "Clusters",
  },
] as const;

type GuardedRoute = (typeof GUARDED_ROUTES)[number];

/**
 * Permission-gated top-level nav items. `MainNavigation` renders exactly this
 * list (icons are attached there), and the Playwright permission tests generate one
 * visible/hidden test pair per entry — a gated nav item can never exist
 * without a test. Order here is the nav order.
 */
const GUARDED_NAV_ITEMS = [
  {
    path: Routes.TOPICS,
    linkText: "Topics",
    permission: "viewTopics",
    hideForSuperAdmin: false,
  },
  {
    path: Routes.CONNECTORS,
    linkText: "Connectors",
    permission: "viewKafkaConnect",
    hideForSuperAdmin: false,
  },
  {
    path: Routes.APPROVALS,
    linkText: "Approve requests",
    permission: "approveAtleastOneRequest",
    // request/approval queues are for regular users only, superadmins use
    // the Angular exec pages instead
    hideForSuperAdmin: true,
  },
  {
    path: Routes.REQUESTS,
    linkText: "My team's requests",
    permission: "requestItems",
    hideForSuperAdmin: true,
  },
] as const;

type GuardedNavItem = (typeof GUARDED_NAV_ITEMS)[number];

export {
  GUARDED_ROUTES,
  GUARDED_NAV_ITEMS,
  type GuardedRoute,
  type GuardedNavItem,
};
