import type { Permission } from "src/domain/auth-user/auth-user-types";
import { Routes } from "src/services/router-utils/types";

/**
 * Single source of truth for permission-guarded routes.
 *
 * `router.tsx` spreads this list into `createPrivateRoute(...)` (attaching
 * the page `element` there), and the e2e permission tests
 * (e2e/tests-mocked/permissions.spec.ts) import it to generate one
 * Authorized/NotAuthorized test pair per entry — so a guarded route can never
 * exist without a test. Keep this file free of JSX/React imports so the e2e
 * package can import it.
 */
export const GUARDED_ROUTES = [
  {
    path: Routes.ADD_CLUSTER,
    permission: "addDeleteEditClusters",
    redirectUnauthorized: Routes.CLUSTERS,
  },
] as const;

export type GuardedRoute = (typeof GUARDED_ROUTES)[number];

/**
 * Permission-gated top-level nav items. `MainNavigation` renders exactly this
 * list (icons are attached there), and the e2e permission tests generate one
 * visible/hidden test pair per entry — a gated nav item can never exist
 * without a test. Order here is the nav order.
 */
export const GUARDED_NAV_ITEMS = [
  {
    path: Routes.APPROVALS,
    linkText: "Approve requests",
    permission: "approveAtleastOneRequest",
  },
  {
    path: Routes.REQUESTS,
    linkText: "My team's requests",
    permission: "requestItems",
  },
] as const;

export type GuardedNavItem = (typeof GUARDED_NAV_ITEMS)[number];
