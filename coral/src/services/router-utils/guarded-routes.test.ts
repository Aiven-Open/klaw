import { routes } from "src/app/router";
import {
  GUARDED_NAV_ITEMS,
  GUARDED_ROUTES,
} from "src/services/router-utils/guarded-routes";
import { Routes } from "src/services/router-utils/types";

/**
 * No-drift guard: every GUARDED_ROUTES entry must actually be registered in
 * the router (router.tsx spreads GUARDED_ROUTES into createPrivateRoute), and
 * every GUARDED_NAV_ITEMS path must be a known route. The e2e permission tests
 * generate one test pair per entry, so these lists are the single source of
 * truth for permission-gated routes and nav items.
 */
describe("guarded-routes", () => {
  it("has at least one guarded route", () => {
    expect(GUARDED_ROUTES.length).toBeGreaterThan(0);
  });

  it("every guarded route is registered in the router", () => {
    const routerSource = JSON.stringify(routes);
    for (const route of GUARDED_ROUTES) {
      expect(routerSource).toContain(`"path":"${route.path}"`);
    }
  });

  it("every gated nav item points at an existing route", () => {
    const allRoutes = Object.values(Routes) as string[];
    for (const item of GUARDED_NAV_ITEMS) {
      expect(allRoutes).toContain(item.path);
    }
  });
});
