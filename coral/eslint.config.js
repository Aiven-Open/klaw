import js from "@eslint/js";
import globals from "globals";
import reactPlugin from "eslint-plugin-react";
import importPlugin from "eslint-plugin-import";
import lodashPlugin from "eslint-plugin-lodash";
import noRelativeImportPathsPlugin from "eslint-plugin-no-relative-import-paths";
import tsParser from "@typescript-eslint/parser";
import tsPlugin from "@typescript-eslint/eslint-plugin";
import eslintConfigPrettier from "eslint-config-prettier";

// ported from the legacy .eslintrc.cjs (deleted in this PR)
const DENY_PAGES_IMPORT = {
  group: ["src/app/pages*"],
  message: "Pages should be only imported from 'src/app/router.tsx'",
};

// @typescript-eslint v8 exposes flat configs as `configs["flat/<name>"]`
// (arrays of config objects) — normalize to a plain rules object
const tsFlatRules = (name) => {
  const c = tsPlugin.configs[`flat/${name}`];
  return Object.assign(
    {},
    ...(Array.isArray(c) ? c : [c]).map((x) => x?.rules ?? {})
  );
};

const config = [
  { ignores: ["dist/**", "types/api.d.ts"] },
  {
    // app source: full TS/react/import ruleset
    files: ["src/**/*.{ts,tsx}"],
    languageOptions: {
      parser: tsParser,
      parserOptions: { ecmaVersion: "latest", sourceType: "module" },
      globals: { ...globals.browser, ...globals.node },
    },
    plugins: {
      react: reactPlugin,
      "@typescript-eslint": tsPlugin,
      import: importPlugin,
      lodash: lodashPlugin,
      "no-relative-import-paths": noRelativeImportPathsPlugin,
    },
    settings: {
      react: { version: "detect" },
      "import/resolver": {
        typescript: { alwaysTryTypes: true },
        node: true,
      },
    },
    rules: {
      ...js.configs.recommended.rules,
      ...reactPlugin.configs.flat.recommended.rules,
      ...tsFlatRules("eslint-recommended"), // turns off no-undef etc. (TS handles those)
      ...tsFlatRules("recommended"),
      ...reactPlugin.configs.flat["jsx-runtime"].rules,
      ...importPlugin.flatConfigs.recommended.rules,
      ...importPlugin.flatConfigs.typescript.rules,
      ...eslintConfigPrettier.rules,
      "no-relative-import-paths/no-relative-import-paths": ["error"],
      "no-unused-vars": "off",
      "no-restricted-imports": ["error", { patterns: [DENY_PAGES_IMPORT] }],
      "@typescript-eslint/no-unused-vars": [
        "error",
        {
          argsIgnorePattern: "^_",
          varsIgnorePattern: "^_",
          ignoreRestSiblings: true,
        },
      ],
      "@typescript-eslint/no-explicit-any": "error",
      "import/no-mutable-exports": "error",
      "import/no-cycle": "error",
      "import/exports-last": "error",
      "import/no-anonymous-default-export": "error",
      "import/group-exports": "error",
      "lodash/import-scope": "error",
      "react/prop-types": "off",
      "import/no-named-as-default": "error",
    },
  },
  {
    // the config itself: ESM, node globals, JS rules only
    files: ["eslint.config.js"],
    languageOptions: {
      sourceType: "module",
      globals: { ...globals.node },
    },
    rules: { ...js.configs.recommended.rules },
  },
  {
    // plain node code (dev proxy, scripts): CommonJS, JS rules only
    files: ["proxy/**/*.js", "scripts/**/*.cjs"],
    languageOptions: {
      sourceType: "commonjs",
      globals: { ...globals.node },
    },
    rules: { ...js.configs.recommended.rules },
  },
  {
    // router.tsx imports pages; page tests and route-utils (NotFound page)
    // import pages directly
    files: [
      "src/app/router.tsx",
      "src/app/pages/**/*.test.tsx",
      "src/services/router-utils/route-utils.tsx",
    ],
    rules: { "no-restricted-imports": "off" },
  },
  {
    // usePermissions() exposes the whole permission map and is only meant for
    // dynamic keys (mapping over GUARDED_NAV_ITEMS / GUARDED_ROUTES). Everywhere
    // else, a static key must go through usePermission(key) / <Can permission=...>
    // so permission access stays greppable. Allowed here: the two list consumers,
    // the test mock helper and test files.
    files: ["src/**/*.{ts,tsx}"],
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
      // tests call createPrivateRoute directly to test it
      "src/**/*.test.{ts,tsx}",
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
];

export default config;
