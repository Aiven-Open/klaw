import { defineConfig, globalIgnores } from "eslint/config";

export default defineConfig([
  globalIgnores([".dist/"]),
  {
    files: ["src/**/*.{ts,tsx}"],
    // usePermissions() exposes the whole permission map and is only meant for
    // dynamic keys (mapping over GUARDED_NAV_ITEMS / GUARDED_ROUTES). Everywhere
    // else, a static key must go through usePermission(key) / <Can permission=...>
    // so permission access stays greppable. Allowed here: the two list consumers,
    // the test mock helper and test files.
    ignores: [
      "src/services/router-utils/route-utils.tsx",
      "src/app/layout/main-navigation/MainNavigation.tsx",
      "src/services/test-utils/**",
      "src/**/*.test.{ts,tsx}",
    ],
    rules: {
      "no-restricted-imports": [
        "error",
        {
          paths: [
            {
              name: "src/app/context-provider/AuthProvider",
              importNames: ["usePermissions"],
              message:
                "usePermissions() is only allowed in route-utils.tsx and MainNavigation.tsx (dynamic keys over GUARDED_ROUTES/GUARDED_NAV_ITEMS). For a static key use usePermission(key) or <Can permission=...>.",
            },
          ],
        },
      ],
    },
  },
  {
    // guarded routes must go through GUARDED_ROUTES (guarded-routes.ts), so each
    // one gets a generated Playwright test pair. createPrivateRoute is only
    // allowed in router.tsx, and there only inside the GUARDED_ROUTES.map(...)
    files: ["src/**/*.{ts,tsx}"],
    ignores: [
      "src/app/router.tsx",
      "src/services/router-utils/route-utils.tsx",
    ],
    rules: {
      "no-restricted-syntax": [
        "error",
        {
          selector: "CallExpression[callee.name='createPrivateRoute']",
          message:
            "createPrivateRoute is only allowed in src/app/router.tsx inside GUARDED_ROUTES.map(...) — add the route to GUARDED_ROUTES in guarded-routes.ts instead.",
        },
      ],
    },
  },
  {
    // inside router.tsx, only calls nested in a .map(...) are allowed
    files: ["src/app/router.tsx"],
    rules: {
      "no-restricted-syntax": [
        "error",
        {
          selector:
            "CallExpression[callee.name='createPrivateRoute']:not(CallExpression[callee.property.name='map'] CallExpression[callee.name='createPrivateRoute'])",
          message:
            "Register guarded routes via GUARDED_ROUTES in guarded-routes.ts (spread with .map here), not with a direct createPrivateRoute call.",
        },
      ],
    },
  },
]);
