# ADR 0001: Permission & role model

- **Status**: Proposed
- **Date**: 2026-12-20
- **Supersedes**: - none

## Context

Klaw's permission system has two layers today:

1. **Backend `PermissionType` enum** (39 constants, `core/.../model/enums/PermissionType.java`)
   - the assignable permissions, stored per role per tenant in the DB. 
   - Users create  their own roles with an arbitrary set of these via the roles UI (`/roles`, `/addRole`,
   `/permissions`). 
   - Each constant has a one-line human-readable description. 
   - Enforcement is server-side per endpoint (`isNotAuthorizedUser` / `@PreAuthorize`).
   - **Seeded default roles**: a fresh instance seeds two roles per tenant via `DefaultDataService.createDefaultRolesPermissions(...)`. Only when `kwrolespermissions` is empty, never overwriting existing rows (`ManageDatabase.java`. New tenants via `EnvsClustersTenantsControllerService.java` with `isSuperAdmin=false`):
     - `USER` (`KwConstants.USER_ROLE`): 
       - all `REQUEST_CREATE/EDIT/DELETE_*`, `REQUEST_CREATE_OPERATIONAL_CHANGES`, all `APPROVE_*`, `VIEW_TOPICS`, `VIEW_CONNECTORS`
     - `SUPERADMIN` (`KwConstants.SUPERADMIN_ROLE`): 
       - the admin/sync set: `ADD_EDIT_DELETE_*`, `SYNC_*`, `MANAGE_CONNECTORS`, `UPDATE_PERMISSIONS`, `UPDATE_SERVERCONFIG`, `ALL_TEAMS_REPORTS`, `APPROVE_ALL_REQUESTS_TEAMS`, `VIEW_*`, `UPDATE_DELETE_MY_TENANT`, `ADD_TENANT`) 
       - plus `SHUTDOWN_KLAW` only on the default tenant. 
       - Note: the default SUPERADMIN has **no** `REQUEST_CREATE_*`, and the default USER **does** have `APPROVE_*` - both shape the composite flags below.
     - `ADMIN` exists in `RolesType` but is not seeded.
         
2. **Frontend flags** 
   - 26 string flags in `AuthenticationInfo`, computed in `UtilControllerService.getAuth()` (`/getAuth`) - what both UIs (Angular `ng-show`/`ng-if`, Coral `permissions.*` / `<Can>` / `GUARDED_ROUTES`) actually gate on.

### Domain model: how tenant, team, user, role and permission relate

Storage (JPA entities in `core/.../dao/`), all scoped by `tenantId`:

- `kwtenants` (`KwTenants`) - the tenants of this instance. One Klaw instance serves multiple tenants (`klaw.max.tenants=200` in `application.properties:160`); first start seeds `DEFAULT_TENANT_ID = 101` (`helpers/KwConstants.java`).
- Creating tenants is gated by the `ADD_TENANT` permission (`EnvsClustersTenantsController`), which by default only the SUPERADMIN on the default tenant has.
- `kwteams` (`Team`, composite key `teamId` + `tenantId`) - teams exist only inside a tenant, a team owns the topics/requests of its members.
- `kwusers` (`UserInfo`) - a user belongs to exactly **one** tenant (no tenant switching, only team switching within the tenant).
- `kwrolespermissions` (`KwRolesPermissions`: `tenantId` + `roleId` -> one row per `permission`) - the role->permission assignment, **defined per tenant**, so the same role name can carry different permissions in different tenants. There is no separate "permission group" entity: a group is the set of `permission` rows of one `(tenantId, roleId)`, plus the composite frontend flags derived from them (below).
- Enums: `RolesType` (`USER`, `ADMIN`, `SUPERUSER`, `SUPERADMIN`) is the role label stored on the user, `PermissionType` (39 constants) is the fine-grained, assignable permission.

### Enforcement and `/getAuth` derivation

- **Backend enforcement**: `CommonUtilsService.isNotAuthorizedUser(principal, PermissionType...)` intersects that set with the required permissions - empty intersection ⇒ not authorized. This is the real enforcer behind every endpoint.
- **Frontend derivation**: `UtilControllerService.getAuth()` (`/api/getAuth`) maps the  set to the flat `AuthenticationInfo` flags: `"Authorized"`/`"NotAuthorized"` per constant via `getPermission(...)`, plus composite flags with explicit semantics:
  - AND: `syncTopicsAcls` = `SYNC_TOPICS` ∧ `SYNC_SUBSCRIPTIONS`
  - OR: `requestItems` = any of `REQUEST_CREATE_TOPICS/_SUBSCRIPTIONS/_SCHEMAS/_CONNECTORS`, `approveAtleastOneRequest` = any `APPROVE_*` + `ADD_EDIT_DELETE_USERS`
  - tenant-conditioned: `showServerConfigEnvProperties` = `UPDATE_SERVERCONFIG` on the default tenant (101) only
  - role-conditioned, no `PermissionType`: `showAddDeleteTenants` = SUPERADMIN on the default tenant only
  - Coral mirrors this mapping in `coral/src/domain/auth-user/permission-type-mapping.ts`
  (`any`/`all` combine semantics; on branch `coral-permission-guards` / PR #3108,
  codegen-checked in CI).

Known problems found while auditing (details in the local working docs, tracked under the
upcoming Angular-removal epic issue, flag mapping verified in `coral/src/domain/auth-user/permission-type-mapping.ts` on branch
`coral-permission-guards` / PR #3108, landing on `main` with that PR):

- **Composite permissions exist only in code**: `syncTopicsAcls` requires `SYNC_TOPICS` AND `SYNC_SUBSCRIPTIONS`; `approveAtleastOneRequest` is an OR over several `APPROVE_*` + `ADD_EDIT_DELETE_USERS`. Nothing in the enum descriptions or  any error message tells a user this - assigning `SYNC_TOPICS` alone silently yields no sync UI. (Also: doc/code drift - `permission-type-mapping.ts` claims `APPROVE_OPERATIONAL_CHANGES` counts toward `approveAtleastOneRequest`, the code does not.)
- **No single source of truth with explanations**: the enum has bare one-line descriptions; combinations, tenant conditions (`showServerConfigEnvProperties`, `showAddDeleteTenants`) and role conditions live only inside `getAuth()` code; the docs can drift from both.
- **Role creation validates nothing**: a custom role can be saved with a permission whose companion is missing, producing a role that "does nothing" visible.
- **Not every endpoint is guarded**: epic #2272 reports endpoints reachable via curl without the required permission - enforcement is not deny-by-default yet. The recent cross-tenant security issues show the blast radius: #3116 (cross-tenant data disclosure via hardcoded default tenant 101), #3115 (cross-user/cross-tenant IDOR in team switching), #3109 (cross-tenant privilege escalation in user/tenant management), #3111 (authorization bypass in approval workflows).
- Coral-side codegen (`coral/scripts/generate-permission-types.cjs`) already emits `PERMISSION_TYPES` + `PERMISSION_TYPE_DESCRIPTIONS` from the enum - the pipeline to generate docs/types from the code source of truth exists and works.

## Decision (proposal)

Make the **code the single source of truth** for the permission model, and derive everything else from it - additively and backwards compatibly:

1. **Enrich `PermissionType.java` with structured metadata per constant**: keep the existing human-readable description, add optional `requires` (AND-companions), `anyOf` (OR-group membership), and a UI grouping/label. Extend `generate-permission-types.cjs` to emit these (e.g. `PERMISSION_TYPE_REQUIREMENTS`),  next to the existing generated `PERMISSION_TYPES` / `PERMISSION_TYPE_DESCRIPTIONS`. The existing jest enum-coverage test (`permission-type-mapping.test.ts` pattern) fails if a constant lacks metadata - no drift possible.
2. **User-facing docs stay hand-written, with a maintenance note**: when a `PermissionType` constant or a frontend-flag combination changes, the permission reference docs (klaw-docs site, and the roles/permissions admin UI text) must be updated in the same PR - permissions change rarely, so no doc-codegen script is maintained; the enum-coverage jest test already fails on enum changes without mapping updates, and can be extended to flag doc updates.
3. **Frontend flags stay derived and stable**: `/getAuth` keeps returning the current 26 flags (both UIs depend on them); per-type flags (e.g. splitting `requestItems` into four) may be **added** later, never renamed/removed.
   - **Safe refactor of the computation** (backwards compatible by construction): replace the hand-written `if` chains in `getAuth()` with **declarative flag specs in code** (flag name + combine rule `allOf`/`anyOf` + role/tenant conditions, e.g. `flag("showAddDeleteTenants", role(SUPERADMIN).and(tenant(DEFAULT)))`), evaluated by one generic method - a plain rule-registry pattern, no rule engine needed. Safety net, all common patterns:
     - the `AuthenticationInfo` DTO stays byte-identical (flags never renamed/removed);
     - **golden-master tests**: snapshot `getAuth()` output over a role × tenant × superadmin matrix before/after - must match exactly;
     - the new evaluator ships behind a **feature toggle** (FF4J/Togglz-style) for instant rollback. No Spring-Boot-specific pattern is needed here; `@ConfigurationProperties` only if specs were ever externalized (they should stay in code).
4. **Role model stays backwards compatible** (open-source product, no forced migrations):
   - Existing roles and their permission sets in users' DBs keep working unchanged.
   - New permissions are additive and default-off; constants are deprecated at most, never removed/renamed.
   - DB changes are additive only (new columns/tables), no data migration of  existing roles.
   - Role creation gets a **warning, not an error**, when a chosen permission's `requires` companions are missing (with an option to add them automatically) - existing custom roles are never modified automatically.
   - Any behavior change in flag computation is behind a feature flag.
5. **Frontend gating continues to be UX-only**; backend `@PreAuthorize` enforcement remains the real enforcer. **Enforcement becomes deny-by-default**: every endpoint has an explicit guard or a documented "any logged-in user" exception, and 401/403 responses are structured (error code + required permission) so the UI can explain.

## Agreed rollout direction (to discuss!)

Sequenced so that security comes first and every step is independently mergeable:

- **Phase 0 (before view porting / Angular removal)**: backend guard audit + deny-by-default + structured 403s (epic #2272 core). Curl works regardless of UI, so this must land before Coral becomes the only UI.
- **Phase A**: enum metadata -> codegen (types + mapping) -> role-save warnings; permission docs updated by hand in the same PR (see Decision point 2).
- **Phase B/C**: finish guards, wire all 26 frontend flags in Coral through the  data-driven `guarded-routes.ts` / `<Can>` mechanism. The first two unambiguous browse flags (`viewTopics`, `viewKafkaConnect`) already land in the current `coral-permission-guards` PR as nav + list-route guards (detail routes later).

Guardrails for all code written now, so future ideas fit later without rework:

1. New gating is always data-driven - no hardcoded permission strings in components.
2. Avoid `isSuperAdminUser` in new code, mark existing gates `TODO(ADR-0001)`.
3. Never change `/getAuth` flags; backend checks added per endpoint as `isNotAuthorizedUser(...)`.
4. DB changes additive only (new nullable columns/tables, defaults = current behavior).
5. Keep error responses structured (code + affected permission).

## Future ideas (not decided in this ADR)

Possible future extension (needs its own ADR + research before deciding): **resource-level permissions** for management actions — e.g. only the owning team may edit/delete/promote a topic (per cluster/env or topic prefix). Note: tenant-global `VIEW_TOPICS` is **intentional** — all topics must be visible so teams can claim/reassign them (see klaw-project.io "Claim a topic"). **Team-level roles were considered and rejected**: ownership is already a team property enforced in the request/approval workflows, so a team role would only duplicate per-user roles. No deny-lists / ReBAC considered for now.

## Consequences


**Positive**
- One place to change a permission (enum) -> types, mapping, and validation update via codegen + tests; user-facing docs are updated in the same PR (Decision point 2).
- Users creating custom roles immediately see that e.g. `SYNC_TOPICS` needs
  `SYNC_SUBSCRIPTIONS` - no more silent no-ops.
- CI `--check` fails if generated types drift from the enum.
- Endpoints are deny-by-default; `curl` without permission gets a structured 403.
- Fully backwards compatible: existing installs and custom roles are untouched.

**Negative / risks**
- Enum metadata adds a maintenance duty (mitigated by the coverage test).
- "Requires" semantics must be defined precisely (AND vs OR vs tenant/role conditions) before codegen - needs the research step below.
- Warning-on-role-save changes admin UX slightly, must stay non-blocking.

**Follow-on ADRs this decision requires**
- ADR for the SUPERADMIN -> permission mapping (research step 1) before any `isSuperAdminUser` gate is remapped.
- ADR for the structured 401/403 error payload format (error code + required  permission), shared by backend and Coral's `ServerErrorAlert` UX.

**Fitness functions (CI checks that keep this decision true)**
- `generate-permission-types.cjs --check` in CI fails if the generated types drift
  from `PermissionType.java`.
- The enum-coverage jest test fails if a `PermissionType` constant lacks metadata.
- `guarded-routes.test.ts` fails if the router stops consuming `GUARDED_ROUTES`.

## Research steps (before implementing)

1. Inventory all `isSuperAdminUser` gates in Coral and decide (in this ADR) how the SUPERADMIN role maps to permissions; only then remap the gates - see the SUPERADMIN  specifics table in `coral/docs/permission-handling.md` (PR #3108). Until then they stay as-is.
2. Inventory **all** composite/conditional flags in `UtilControllerService.getAuth()` and classify: AND (syncTopicsAcls), OR (approveAtleastOneRequest, requestItems), tenant-conditioned (showServerConfigEnvProperties), role-conditioned (showAddDeleteTenants). Resolve the `APPROVE_OPERATIONAL_CHANGES` doc/code drift.
3. Audit **all** API endpoints for missing guards (deny-by-default) and define the  structured 401/403 payload (error code + required permission).
4. Decide whether per-type request flags (split of `requestItems`) are worth adding  to `AuthenticationInfo` (additive) so UIs can gate individual request buttons.
5. Decide role-creation validation UX (warn vs auto-add companions).
6. Decide how the roles/permissions admin UI (currently Angular, port pending) shows  the metadata.
7. Only then: implement enum metadata -> codegen -> role-save warnings, each as a small backwards-compatible change; update user-facing docs in the same PR.

## References

- `core/src/main/java/io/aiven/klaw/model/enums/PermissionType.java`, `.../enums/RolesType.java`
- `core/src/main/java/io/aiven/klaw/dao/KwTenants.java`, `dao/Team.java`, `dao/UserInfo.java`, `dao/KwRolesPermissions.java`
- `core/src/main/java/io/aiven/klaw/service/CommonUtilsService.java` (`getPermissions`, `isNotAuthorizedUser`, `getAuthority`)
- `core/src/main/java/io/aiven/klaw/service/UtilControllerService.java` (`getAuth()`)
- `core/src/main/java/io/aiven/klaw/config/ManageDatabase.java` (`rolesPermsMapPerTenant`, `loadRolesForAllTenants`)
- `core/src/main/java/io/aiven/klaw/helpers/KwConstants.java` (`DEFAULT_TENANT_ID = 101`); `application.properties` (`klaw.max.tenants=200`)
- `core/src/main/java/io/aiven/klaw/controller/EnvsClustersTenantsController.java` (`ADD_TENANT` gate)
- `coral/scripts/generate-permission-types.cjs`, `coral/src/domain/auth-user/permission-types.generated.ts`,
  `coral/src/domain/auth-user/permission-type-mapping.ts` (+ test), `coral/docs/permission-handling.md`
  - on branch `coral-permission-guards` (PR #3108), landing on `main` with that PR
- Angular-removal plan + permission roadmap: local working docs, to be tracked under the
  upcoming Angular-removal epic issue (not in git yet)
- GitHub epic #2272 "Permission based control for users"; PR #3108
- Fine-grained API guard reviews (Phase 0 scope): #2278 (Connector APIs), #2279 (Schema APIs)
- Cross-tenant / authz security issues motivating deny-by-default: #3109, #3111, #3115, #3116 (and related #3110-#3114, #3117)
