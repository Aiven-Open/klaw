import { routes } from "src/app/router";
import { GUARDED_ROUTES } from "src/services/router-utils/guarded-routes";
import { PrivateRoute } from "src/services/router-utils/route-utils";
import { RouteObject } from "react-router-dom";
import { type ReactElement } from "react";

/**
 * No-drift guard: every GUARDED_ROUTES entry must be registered in the router
 * as a guarded route — i.e. wrapped in PrivateRoute with the same permission and
 * redirect, not just present as a path. The Playwright permission tests
 * generate one test pair per entry, so this list is the single source of truth
 * for permission-gated routes. (Nav items are covered by MainNavigation.test.tsx.)
 */

// routes form a tree via `children`; find the route object for a path
function findRoute(
  routeList: Array<RouteObject>,
  path: string
): RouteObject | undefined {
  for (const route of routeList) {
    if (route.path === path) {
      return route;
    }
    if (route.children) {
      const found = findRoute(route.children, path);
      if (found) {
        return found;
      }
    }
  }
  return undefined;
}

describe("guarded-routes", () => {
  it("has at least one guarded route", () => {
    expect(GUARDED_ROUTES.length).toBeGreaterThan(0);
  });

  for (const route of GUARDED_ROUTES) {
    it(`${route.path} is registered as a guarded route (PrivateRoute with ${route.permission})`, () => {
      const registered = findRoute(routes, route.path);
      expect(registered).toBeDefined();
      const element = registered?.element as ReactElement<{
        permission: string;
        redirectUnauthorized: string;
      }>;
      expect(element.type).toBe(PrivateRoute);
      expect(element.props.permission).toBe(route.permission);
      expect(element.props.redirectUnauthorized).toBe(
        route.redirectUnauthorized
      );
    });
  }
});
