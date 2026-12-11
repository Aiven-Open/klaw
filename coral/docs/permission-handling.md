# Permission handling in Coral

<!-- auto-generated-toc-start -->

## Table of Contents

- [Backend: source of truth](#backend-source-of-truth)
  - [Backend files that define the permission model](#backend-files-that-define-the-permission-model)
  - [Data flow: backend → frontend](#data-flow-backend--frontend)
  - [How the frontend stays in sync](#how-the-frontend-stays-in-sync)
  - [What a backend dev needs to know when changing permissions](#what-a-backend-dev-needs-to-know-when-changing-permissions)
- [Core principle: declare, don't branch](#core-principle-declare-dont-branch)
- [The layered model (frontend side)](#the-layered-model-frontend-side)
- [Single source of truth for routing: the route config](#single-source-of-truth-for-routing-the-route-config)
- [Component-level gating (planned for future)](#component-level-gating-planned-for-future)
- [Unauthorized behavior](#unauthorized-behavior)
- [Patterns considered](#patterns-considered)
- [Adding a new permission-guarded view (checklist)](#adding-a-new-permission-guarded-view-checklist)
- [Route permission reference](#route-permission-reference)
  - [Unguarded routes (any logged-in user; nav always visible)](#unguarded-routes-any-logged-in-user-nav-always-visible)
  - [Guarded routes and nav items (current)](#guarded-routes-and-nav-items-current)
  - [Admin / sync routes (not Coral routes yet; nav links still go to the Angular app)](#admin--sync-routes-not-coral-routes-yet-nav-links-still-go-to-the-angular-app)
  - [Deliberate deviations from the Angular app](#deliberate-deviations-from-the-angular-app)
- [Key files](#key-files)

<!-- auto-generated-toc-end -->

How permissions are structured, enforced, and tested in the Coral (React) frontend.
**Goal**: no clickable UI fails with a backend error.

Important: UI gating is UX only, the backend (`isNotAuthorizedUser` / `@PreAuthorize`) remains the real enforcer.
**The backend is the source of truth for everything permission-related**. The frontend only mirrors it.

---

## Backend: source of truth

All permission data originates in the Java backend. The frontend never invents, renames, or reinterprets a
permission, it only mirrors what the backend ships.

### Backend files that define the permission model

- `core/src/main/java/io/aiven/klaw/model/enums/PermissionType.java` — the assignable fine-grained permissions (stored per role per tenant), e.g. `REQUEST_CREATE_TOPICS`, `APPROVE_TOPICS`, `SYNC_TOPICS`
- `core/src/main/java/io/aiven/klaw/model/enums/RolesType.java` — the four hard-coded roles: `USER`, `ADMIN`, `SUPERUSER`, `SUPERADMIN`
- `core/src/main/java/io/aiven/klaw/model/response/AuthenticationInfo.java` — the flat response DTO. Its string fields are what `/getAuth` returns to the frontend; the permission flags among them (`viewTopics`, `addUser`, …) become the frontend `Permission` union
- `core/src/main/java/io/aiven/klaw/service/UtilControllerService.java` (`getAuth()`) — builds the `AuthenticationInfo` from the backend `PermissionType`s; this is where fine-grained permissions are mapped onto the flat frontend flags (e.g. `syncTopicsAcls` requires both `SYNC_TOPICS` and `SYNC_SUBSCRIPTIONS`)
- `core/src/main/java/io/aiven/klaw/controller/UtilController.java` (`/getAuth`) — the REST endpoint that serves `AuthenticationInfo` to the frontend
- `core/src/main/java/io/aiven/klaw/service/DefaultDataService.java` (`createDefaultRolesPermissions`) — default role → permission assignments
- `openapi.yaml` (repo root) — generated from the Java backend via springdoc (`springdoc.api-docs.version=openapi_3_1` in `application.properties`). `AuthenticationInfo` in this spec is what the frontend types are generated from

### Data flow: backend → frontend

```
PermissionType.java ──┐
RolesType.java ───────┤
                      ▼
UtilControllerService.getAuth()  maps PermissionTypes -> flat flags
                      │
                      ▼
AuthenticationInfo.java  ──►  /getAuth (UtilController.java)  -->  Coral AuthUser.permissions
                      │                                              │
                      ▼ (springdoc)                                  ▼
                openapi.yaml ──► coral/types/api.d.ts ──► KlawApiModel<"AuthenticationInfo">
                                                      └──► type-level drift assertions
```

Every value in `AuthUser.permissions` is the string `"Authorized"` or
`"NotAuthorized"`, computed in `UtilControllerService` from the user's role
permissions. The frontend treats them as opaque strings.

### How the frontend stays in sync

Three layers make a backend permission change impossible to miss on the frontend. A change that forgets the frontend fails `tsc`, a unit test, or CI:

1. **Generated API types.** `openapi.yaml` is regenerated from the Java backend (springdoc). The CI workflow `.github/workflows/workflow-check-openapi-changes.yaml` detects changes to `openapi.yaml` on PRs and runs `pnpm extract-api-types` in `coral/` (`openapi-typescript ../openapi.yaml --output types/api.d.ts`), committing the regenerated `coral/types/api.d.ts`. A renamed/added field in `AuthenticationInfo.java` therefore changes `KlawApiModel<"AuthenticationInfo">`.

2. **Type-level exhaustiveness check (compile-time, TS).** `coral/src/domain/auth-user/auth-user-types.ts` asserts via `AssertNever<Exclude<…>>` in both directions that the hand-written `Permission` union exactly matches the permission-flag keys of `KlawApiModel<"AuthenticationInfo">`. A small `NonPermissionKeys` exclusion list (username, teamname, ...) is itself exhaustiveness-checked so it cannot rot. A backend change that is not reflected in the frontend fails `tsc`.

3. **Enum coverage test in jest & codegen.**
   `coral/scripts/generate-permission-types.cjs` parses the enum constants out of `PermissionType.java` and writes `coral/src/domain/auth-user/permission-types.generated.ts` (`pnpm generate:permission-types`). CI runs the script with `--check` (in `.github/workflows/permission-playwright-tests.yaml`, job `codegen-check`) and fails if the generated file is stale. The jest test `coral/src/domain/auth-user/permission-type-mapping.test.ts` then asserts that every generated constant is classified in `coral/src/domain/auth-user/permission-type-mapping.ts` - either mapped to a frontend flag in `PERMISSION_TYPE_MAPPING` or explicitly listed as backend-only in `UNMAPPED_PERMISSION_TYPES`. A new backend `PermissionType` without a frontend classification fails CI.

### What a backend dev needs to know when changing permissions

- Adding/renaming a field in `AuthenticationInfo.java`: update the `Permission` union and `NonPermissionKeys` in `auth-user-types.ts` so `tsc` passes, and regenerate `coral/types/api.d.ts` (`pnpm extract-api-types`).
- Adding a constant to `PermissionType.java`: regenerate `permission-types.generated.ts` (`pnpm --dir coral
generate:permission-types`) and classify the constant in `permission-type-mapping.ts` (map it to a frontend flag, or add it to `UNMAPPED_PERMISSION_TYPES` if it stays backend-only). The jest test and the CI `--check` enforce this.
- Changing how `UtilControllerService.getAuth()` maps `PermissionType`s onto the flat flags: update the comment in `permission-type-mapping.ts`, which documents the mapping (e.g. which flags require multiple permissions).

---

## Core principle: declare, don't branch

Components should never scatter imperative permission checks:

```tsx
// ❌ bad - every component knows about permissions, easy to forget, hard to audit
const { permissions } = useAuthContext();
if (permissions.addUser) {
  return <Button />;
}
```

Instead, declare intent and let a single mechanism enforce it:

```tsx
// ✅ good - the component declares what it needs
<Can permission="addUser">
  <Button />
</Can>
```

Rule of thumb: **components never read `permissions[...]` directly** - always go through `<Can>` or a `usePermission()` hook so permission logic stays in one layer.

## The layered model (frontend side)

Permissions answer different questions at different layers. All three are needed:

```
Layer 1 - Route guard:   "Can the user be on this page at all?"   → route config metadata
Layer 2 - <Can>:         "Should this button/link render?"        → component wrapper
Layer 3 - Backend:       "Is this API call actually allowed?"     → always the real enforcer
```

Route guards alone cannot cover everything: a page like Clusters shows a list to everyone but edit/delete buttons only for admins. That intra-page gating is what `<Can>` is for. But route guards are the backbone - coarse, centralized, and the nav derives from them.

## Single source of truth for routing: the route config

On the frontend, the route config is the single source of truth for _which UI is guarded by which permission_. (The backend remains the source of truth for the permissions themselves - see above.) Route config entries carry an optional `permission` field, and everything derives from it:

```
route config (permission field)
    ├── router guard checks it       → page access
    ├── MainNavigation reads it      → nav visibility (nav and routes cannot drift)
    └── e2e tests generate from it   → every guarded route has a test
```

Current implementation: `coral/src/services/router-utils/guarded-routes.ts` holds `GUARDED_ROUTES` and `GUARDED_NAV_ITEMS` as data (no JSX/React imports, so the e2e package can import it too). `router.tsx` spreads `GUARDED_ROUTES` into `createPrivateRoute(...)`; `MainNavigation.tsx` renders `GUARDED_NAV_ITEMS`.

The jest test `guarded-routes.test.ts` asserts the router actually consumes them, and the Playwright suite `e2e/tests-mocked/permissions.spec.ts` generates one Authorized/NotAuthorized test pair per entry - so a guarded route or nav item can never exist without a test.

## Component-level gating (planned for future)

For elements within a page (buttons, links, tabs), use the `<Can>` component:

```tsx
<Can permission="addDeleteEditClusters">
  <Button>Edit cluster</Button>
</Can>
```

`<Can>` is will be a thin wrapper over a `usePermission("<key>")` hook, which itself is a thin wrapper over `useAuthContext().permissions` - no extra request, `/getAuth` already ships the full map.

Naming: `<Can>`. The prop is a single key of the `Permission` union in `coral/src/domain/auth-user/auth-user-types.ts`.

## Unauthorized behavior

- Route guard: unauthorized direct URL access shows an inline `NotAuthorized` view with a generic message - never a silent redirect, and never naming the internal permission key (avoids disclosing which permissions exist).
- Hidden entry points: when a permission is `NotAuthorized`, the nav item / link / button leading to it is hidden everywhere.
- The backend still rejects the API call as a backstop regardless of UI state.

## Patterns considered

- **Route guards with metadata** — ✅ adopted as layer 1
- **Declarative permission component** (`<Can>`, CASL / Laravel `@can`, react-admin `<CanAccess>`) — ✅ will be adopted as layer 2
- **Derived navigation** (nav built from route config) — ✅ adopted, prevents drift
- **Ability/policy objects** (CASL `AbilityBuilder`) — ❌ overkill; the flat `Permission` union is the contract
- **HOCs** (`withPermission`) — ❌ not used; older React pattern
- **Resource/action abstraction** (react-admin resources) — ❌ not needed for our flat model

## Adding a new permission-guarded view (checklist)

1. Add the entry to `GUARDED_ROUTES` (and `GUARDED_NAV_ITEMS` if it has a nav item) in `guarded-routes.ts` - data only, no JSX/React imports in that file.
2. Attach the page element in `router.tsx` via `GUARDED_ROUTE_ELEMENTS`.
3. Attach the icon in `MainNavigation.tsx` via `NAV_ITEM_ICONS`.
4. If the view consumes a new frontend permission flag: add it to the `Permission` union in `auth-user-types.ts`, map it in `permission-type-mapping.ts`, and regenerate `permission-types.generated.ts` if the backend enum changed.
5. Tests are generated automatically from the lists - verify they cover the new entry. Run `pnpm test-mocked` (e2e) and the jest suites.
6. Update the "Route permission reference" section below if the route's permission behavior is non-obvious.

## Route permission reference

One authoritative list of every route and which permission guards it. The invariant
for every guarded route: renders only when the permission is `"Authorized"`; when
`"NotAuthorized"` the entry point is hidden everywhere and direct URL access shows
an inline `NotAuthorized` (generic message, no internal permission key) - never a
silent redirect. Unguarded routes render for any logged-in user; the backend remains
the real enforcer.

### Unguarded routes (any logged-in user; nav always visible)

- `/` - Dashboard
- `/topics` and all `/topic/:topicName/*` tabs (overview, subscriptions, messages, schema, readme, history, settings)
- `/connectors` and all `/connector/:connectorName/*` tabs (overview, readme, history, settings)
- `/activity-log`
- `/configuration/environments` + kafka / schema-registry / kafka-connect tabs
- `/configuration/teams` (list), `/configuration/users` (list), `/configuration/clusters` (list; edit/delete buttons component-gated, see below)
- `/user/profile`, `/user/change-password`, `/user/tenant-info`

### Guarded routes and nav items (current)

- `/requests/*` (topics, acls, schemas, connectors) - guard `requestItems`; nav "My team's requests"
- `/approvals/*` - nav behind `approveAtleastOneRequest`; per-tab guards `approveDeclineTopics` / `approveDeclineSubscriptions` / `approveDeclineSchemas` / `approveDeclineConnectors`; hidden for SUPERADMIN
- Request-creation flows (`/topics/request`, `/topic/:topicName/subscribe`, `/topic/:topicName/request-schema`, `/request/acl`, `/request/schema`, `/connectors/request`, request-update/promotion routes) - guard `requestItems`; entry buttons hidden via `<Can permission="requestItems">`
- `/configuration/clusters/add` - guard `addDeleteEditClusters` (the only route in `GUARDED_ROUTES` today); "Add cluster" button on the Clusters page gated by the same permission

### Admin / sync routes (not Coral routes yet; nav links still go to the Angular app)

Same rule applies when ported - `Authorized` → nav/link visible + route renders;
`NotAuthorized` → hidden everywhere + inline `NotAuthorized` on direct access:

- `/synchronizeTopics`, `/synchronizeAcls` - `syncTopicsAcls`; `/syncBackTopics` - `syncBackTopics`; `/syncBackAcls` - `syncBackAcls`; `/synchronizeSchemas` - `syncSchemas`; `/syncBackSchemas` - `syncBackSchemas`; `/syncConnectors` - `syncConnectors`; `/manageConnectors` - `manageConnectors`
- `/execUsers`, `/registrationReview` - `addUser`; `/tenants`, `/addTenant` - `showAddDeleteTenants` (SUPERADMIN + default tenant)
- `/roles`, `/addRole`, `/permissions` - `canUpdatePermissions` / `addEditRoles`
- `/addUser`, `/modifyUser` - `addUser`; `/addTeam`, `/modifyTeam` - `addTeams`
- `/addEnv`, `/addSchemaEnv`, `/addKafkaConnectEnv`, `/modifyEnv` - `addDeleteEditEnvs`; `/modifyCluster` - `addDeleteEditClusters`
- `/execOperationalChanges`, `/myOperationalRequests`, `/requestConsumerOffsetReset` - `approveDeclineOperationalReqs` / `REQUEST_CREATE_OPERATIONAL_CHANGES`
- `/serverConfig` - `updateServerConfig` / `showServerConfigEnvProperties`

### Deliberate deviations from the Angular app

- Coral `/topics` and `/connectors` are unguarded (any logged-in user); Angular gates the nav items with `viewTopics` / `viewKafkaConnect`. Both apps only check login on the page route itself; the backend enforces the API.
- `/serverConfig` (Settings) is guarded by `updateServerConfig` in the target; Angular shows the Settings nav entry to everyone and enforces server-side.
- Not permission-mapped (porting backlog): `/analytics`, `/metrics`, `/monitorEnvs`, `/docs`, `/helpwizard`, `/feedback`, and the public auth pages (`/login`, `/register`, `/forgotPassword`, `/terms`, `/newADUser`, `/registrationReview`).

## Key files

Backend (source of truth):

- `core/src/main/java/io/aiven/klaw/model/enums/PermissionType.java`
- `core/src/main/java/io/aiven/klaw/model/enums/RolesType.java`
- `core/src/main/java/io/aiven/klaw/model/response/AuthenticationInfo.java`
- `core/src/main/java/io/aiven/klaw/service/UtilControllerService.java` (`getAuth`)
- `core/src/main/java/io/aiven/klaw/controller/UtilController.java` (`/getAuth`)
- `openapi.yaml` (repo root, generated via springdoc)

Frontend:

- `coral/src/services/router-utils/guarded-routes.ts` - guarded routes + nav items as data
- `coral/src/app/router.tsx` - consumes `GUARDED_ROUTES`
- `coral/src/app/layout/main-navigation/MainNavigation.tsx` - consumes `GUARDED_NAV_ITEMS`
- `coral/src/domain/auth-user/auth-user-types.ts` - `Permission` union + type-level drift assertions
- `coral/src/domain/auth-user/permission-type-mapping.ts` - frontend flag → backend enum mapping
- `coral/src/domain/auth-user/permission-types.generated.ts` - generated from backend
- `coral/scripts/generate-permission-types.cjs` - codegen script
- `coral/types/api.d.ts` - generated from `openapi.yaml` via `pnpm extract-api-types`
- `coral/src/app/components/PermissionCheck.tsx` - existing guard (to become `<Can>`)
- `e2e/tests-mocked/permissions.spec.ts` - generated permission Playwright tests
