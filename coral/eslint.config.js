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
];

export default config;
