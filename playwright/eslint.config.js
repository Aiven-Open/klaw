import js from "@eslint/js";
import globals from "globals";
import tsParser from "@typescript-eslint/parser";
import tsPlugin from "@typescript-eslint/eslint-plugin";
import eslintConfigPrettier from "eslint-config-prettier";

// ported from the legacy .eslintrc.cjs (deleted in this PR)
// @typescript-eslint v8 exposes flat configs as `configs["flat/<name>"]`
// (arrays of config objects) — normalize to a plain rules object
const tsFlatRules = (name) => {
  const c = tsPlugin.configs[`flat/${name}`];
  return Object.assign(
    {},
    ...(Array.isArray(c) ? c : [c]).map((x) => x?.rules ?? {}),
  );
};

export default [
  {
    ignores: [
      "node_modules/**",
      "playwright-report/**",
      "test-results/**",
      // not part of the tsconfig project (type-aware linting is on)
      "eslint.config.js",
    ],
  },
  {
    files: ["**/*.{ts,tsx,js,cjs,mjs}"],
    languageOptions: {
      parser: tsParser,
      parserOptions: {
        ecmaVersion: "latest",
        sourceType: "module",
        project: true,
        tsconfigRootDir: import.meta.dirname,
      },
      globals: { ...globals.node },
    },
    plugins: { "@typescript-eslint": tsPlugin },
    rules: {
      ...js.configs.recommended.rules,
      ...tsFlatRules("eslint-recommended"),
      ...tsFlatRules("recommended"),
      ...tsFlatRules("stylistic"),
      ...eslintConfigPrettier.rules,
    },
  },
];
