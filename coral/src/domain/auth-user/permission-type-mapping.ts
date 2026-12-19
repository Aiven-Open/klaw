// `import type` so this file can also be imported from the playwright package
import type { Permission } from "src/domain/auth-user/auth-user-types";
import type { PermissionType } from "src/domain/auth-user/permission-types.generated";

/**
 * Maps every frontend permission flag (keys of `AuthUser.permissions`,
 * fed by /getAuth) to the backend `PermissionType`
 * (core/src/main/java/io/aiven/klaw/model/enums/PermissionType.java)
 * that produce it in UtilControllerService.getAuth().
 *
 * `combine` states how the listed constants produce the flag:
 * "any" = one of them suffices (OR), "all" = all are required (AND).
 * Verified against UtilControllerService.getAuth().
 *
 * `permission-type-mapping.test.ts` asserts that every backend enum constant
 * (from the generated permission-types.generated.ts) is covered by
 * PERMISSION_TYPE_MAPPING or UNMAPPED_PERMISSION_TYPES. A new backend
 * permission fails the test until it is classified here. The
 * `Record<Permission, ...>` type makes tsc fail when a frontend flag has
 * no entry.
 */

/** Backend PermissionType constants and how they combine into a frontend flag. */
type PermissionSource = {
  types: PermissionType[];
  combine: "any" | "all";
  /** extra conditions that are not PermissionTypes (tenant / role) */
  note?: string;
};

const PERMISSION_TYPE_MAPPING: Record<Permission, PermissionSource> = {
  viewTopics: { types: ["VIEW_TOPICS"], combine: "any" },
  viewKafkaConnect: { types: ["VIEW_CONNECTORS"], combine: "any" },
  // OR: any of the four request-creation permissions
  requestItems: {
    types: [
      "REQUEST_CREATE_TOPICS",
      "REQUEST_CREATE_SUBSCRIPTIONS",
      "REQUEST_CREATE_SCHEMAS",
      "REQUEST_CREATE_CONNECTORS",
    ],
    combine: "any",
  },
  approveDeclineTopics: { types: ["APPROVE_TOPICS"], combine: "any" },
  approveDeclineSubscriptions: {
    types: ["APPROVE_SUBSCRIPTIONS"],
    combine: "any",
  },
  approveDeclineSchemas: { types: ["APPROVE_SCHEMAS"], combine: "any" },
  approveDeclineConnectors: { types: ["APPROVE_CONNECTORS"], combine: "any" },
  approveDeclineOperationalReqs: {
    types: ["APPROVE_OPERATIONAL_CHANGES"],
    combine: "any",
  },
  // OR over the approveDecline* flags and addUser (verified in getAuth();
  // APPROVE_OPERATIONAL_CHANGES is NOT part of this OR in the backend code)
  approveAtleastOneRequest: {
    types: [
      "APPROVE_TOPICS",
      "APPROVE_SUBSCRIPTIONS",
      "APPROVE_SCHEMAS",
      "APPROVE_CONNECTORS",
      "ADD_EDIT_DELETE_USERS",
    ],
    combine: "any",
  },
  // AND: both SYNC_TOPICS and SYNC_SUBSCRIPTIONS are required
  syncTopicsAcls: {
    types: ["SYNC_TOPICS", "SYNC_SUBSCRIPTIONS"],
    combine: "all",
  },
  syncBackTopics: { types: ["SYNC_BACK_TOPICS"], combine: "any" },
  syncBackAcls: { types: ["SYNC_BACK_SUBSCRIPTIONS"], combine: "any" },
  syncSchemas: { types: ["SYNC_SCHEMAS"], combine: "any" },
  syncBackSchemas: { types: ["SYNC_BACK_SCHEMAS"], combine: "any" },
  syncConnectors: { types: ["SYNC_CONNECTORS"], combine: "any" },
  manageConnectors: { types: ["MANAGE_CONNECTORS"], combine: "any" },
  addUser: { types: ["ADD_EDIT_DELETE_USERS"], combine: "any" },
  addTeams: { types: ["ADD_EDIT_DELETE_TEAMS"], combine: "any" },
  addDeleteEditClusters: {
    types: ["ADD_EDIT_DELETE_CLUSTERS"],
    combine: "any",
  },
  addDeleteEditEnvs: { types: ["ADD_EDIT_DELETE_ENVS"], combine: "any" },
  addEditRoles: { types: ["ADD_EDIT_DELETE_ROLES"], combine: "any" },
  canUpdatePermissions: { types: ["UPDATE_PERMISSIONS"], combine: "any" },
  updateServerConfig: { types: ["UPDATE_SERVERCONFIG"], combine: "any" },
  showServerConfigEnvProperties: {
    types: ["UPDATE_SERVERCONFIG"],
    combine: "any",
    note: "default tenant only",
  },
  showAddDeleteTenants: {
    types: [],
    combine: "any",
    note: "SUPERADMIN role on the default tenant; no PermissionType involved",
  },
  canShutdownKw: { types: ["SHUTDOWN_KLAW"], combine: "any" },
};

/**
 * Backend PermissionType constants that intentionally have no frontend
 * permission flag today (enforced-only server-side, or feeding non-flag
 * fields like klawOptionalPermissionNewTopicCreation).
 */
const UNMAPPED_PERMISSION_TYPES: PermissionType[] = [
  "REQUEST_EDIT_TOPICS",
  "REQUEST_DELETE_TOPICS",
  "REQUEST_CREATE_OPERATIONAL_CHANGES",
  "REQUEST_DELETE_SUBSCRIPTIONS",
  "REQUEST_DELETE_SCHEMAS",
  "REQUEST_DELETE_CONNECTORS",
  "APPROVE_TOPICS_CREATE",
  "APPROVE_ALL_REQUESTS_TEAMS",
  "ALL_TEAMS_REPORTS",
  "ADD_TENANT",
  "UPDATE_DELETE_MY_TENANT",
  "FULL_ACCESS_USERS_TEAMS_ROLES",
];

export { PERMISSION_TYPE_MAPPING, UNMAPPED_PERMISSION_TYPES };
export type { PermissionSource };
