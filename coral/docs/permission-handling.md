# Permission handling in Coral

UI gating is UX only, the backend (`isNotAuthorizedUser` / `@PreAuthorize`) remains the real enforcer. Coral gates the UI at three levels, all driven by one data file:

1. **Routes** - `GUARDED_ROUTES` in `src/services/router-utils/guarded-routes.ts`. `router.tsx` spreads the list into `createPrivateRoute(...)`, unauthorized users are redirected with a toast. The file stays JSX-free so the playwright package can import it.
2. **Navigation** - `GUARDED_NAV_ITEMS` in the same file, rendered by `MainNavigation`.
3. **Components / buttons** - `usePermission("<key>")` hook (from `src/app/context-provider/AuthProvider.tsx`, thin wrapper over `usePermissions()`; `/getAuth` already ships the full map) and the `<Can permission="<key>" fallback={…}>` component (`src/app/components/Can.tsx`). No fallback = hide, like Angular's `ng-show`/`ng-if`.

Access layers (enforced by types **and** lint): `useAuthenticatedUser()` returns the user **without** `permissions` (`Omit<AuthUser, "permissions">`); permissions are only read via `usePermission(key)` (static keys) or `usePermissions()` (dynamic keys, e.g. mapping over `GUARDED_NAV_ITEMS`). `usePermissions()` is restricted by ESLint `no-restricted-imports` to `route-utils.tsx` and `MainNavigation.tsx` (the list consumers) — everywhere else a static key must go through `usePermission(key)` / `<Can>`. In unit tests, mock all three hooks via `mockAuthUser()` (`src/services/test-utils/mock-auth.ts`, see [Frontend Testing](frontend-testing.md#mocking-auth--permissions)).

The permission keys are the flat flags of the `Permission` union (`src/domain/auth-user/auth-user-types.ts`), mapped to the backend `PermissionType` enum in `src/domain/auth-user/permission-type-mapping.ts` (generated types from
`scripts/generate-permission-types.cjs`).

### Why this shape

Keeping routes/nav as data means the Playwright suite (`playwright/tests-mocked-api/permissions.spec.ts`) can generate one Authorized/NotAuthorized test pair per entry, and `guarded-routes.test.ts` fails if the router stops consuming
the list - a guarded route or nav item can never exist without a test.

### SUPERADMIN specifics (interim, until the permission ADR decides)

The SUPERADMIN **role** still exists in the backend; Coral UI gating should become pure
permission flags over time. Known specifics (verified in `UtilControllerService.getAuth()`

- `DefaultDataService`):

* The default SUPERADMIN role has **no** `REQUEST_CREATE_*`, so `requestItems` is
  NotAuthorized for superadmins by permission, not by role.
* `approveAtleastOneRequest` (OR over `APPROVE_*` + `ADD_EDIT_DELETE_USERS`) **is**
  Authorized for superadmins via `ADD_EDIT_DELETE_USERS` — currently masked in the nav
  by `hideForSuperAdmin` in `GUARDED_NAV_ITEMS`.
* `showAddDeleteTenants` is role- AND tenant-conditioned (SUPERADMIN on the default
  tenant) and has no `PermissionType`; it stays role-based. `showServerConfigEnvProperties`
  is tenant-conditioned (`UPDATE_SERVERCONFIG` on the default tenant only).

### Future direction

Per-type request flags, per-tab approval guards, and a code-level source of truth for
permission combinations incl. role/tenant conditions (tracked separately in a
permission-architecture ADR proposal). Browse-view guards (`viewTopics`/
`viewKafkaConnect` nav + list routes) are implemented via `GUARDED_NAV_ITEMS` /
`GUARDED_ROUTES`.
