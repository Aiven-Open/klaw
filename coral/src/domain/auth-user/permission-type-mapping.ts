// `import type` so this file can also be imported from the e2e package
import type { Permission } from "src/domain/auth-user/auth-user-types";
import type { PermissionType } from "src/domain/auth-user/permission-types.generated";

/**
 * Maps every frontend permission flag (keys of `AuthUser.permissions`,
 * fed by /getAuth) to the backend `PermissionType`
 * (core/src/main/java/io/aiven/klaw/model/enums/PermissionType.java)
 * that produce it in UtilControllerService.
 *
 * `permission-type-mapping.test.ts` asserts that every backend enum constant
 * (from the generated permission-types.generated.ts) is covered by
 * PERMISSION_TYPE_MAPPING or UNMAPPED_PERMISSION_TYPES. A new backend
 * permission fails the test until it is classified here. The
 * `Record<Permission, ...>` type makes tsc fail when a frontend flag has
 * no entry.
 */

/** PermissionType enum constants mapped onto a frontend flag. */
const PERMISSION_TYPE_MAPPING: Record<Permission, PermissionType[]> = {
  viewTopics: ["VIEW_TOPICS"],
  viewKafkaConnect: ["VIEW_CONNECTORS"],
  requestItems: [
    "REQUEST_CREATE_TOPICS",
    "REQUEST_CREATE_SUBSCRIPTIONS",
    "REQUEST_CREATE_SCHEMAS",
    "REQUEST_CREATE_CONNECTORS",
  ],
  approveDeclineTopics: ["APPROVE_TOPICS"],
  approveDeclineSubscriptions: ["APPROVE_SUBSCRIPTIONS"],
  approveDeclineSchemas: ["APPROVE_SCHEMAS"],
  approveDeclineConnectors: ["APPROVE_CONNECTORS"],
  approveDeclineOperationalReqs: ["APPROVE_OPERATIONAL_CHANGES"],
  // Authorized if any approveDecline* flag or addUser is Authorized.
  approveAtleastOneRequest: [
    "APPROVE_TOPICS",
    "APPROVE_SUBSCRIPTIONS",
    "APPROVE_SCHEMAS",
    "APPROVE_CONNECTORS",
    "APPROVE_OPERATIONAL_CHANGES",
    "ADD_EDIT_DELETE_USERS",
  ],
  // Both SYNC_TOPICS and SYNC_SUBSCRIPTIONS are required.
  syncTopicsAcls: ["SYNC_TOPICS", "SYNC_SUBSCRIPTIONS"],
  syncBackTopics: ["SYNC_BACK_TOPICS"],
  syncBackAcls: ["SYNC_BACK_SUBSCRIPTIONS"],
  syncSchemas: ["SYNC_SCHEMAS"],
  syncBackSchemas: ["SYNC_BACK_SCHEMAS"],
  syncConnectors: ["SYNC_CONNECTORS"],
  manageConnectors: ["MANAGE_CONNECTORS"],
  addUser: ["ADD_EDIT_DELETE_USERS"],
  addTeams: ["ADD_EDIT_DELETE_TEAMS"],
  addDeleteEditClusters: ["ADD_EDIT_DELETE_CLUSTERS"],
  addDeleteEditEnvs: ["ADD_EDIT_DELETE_ENVS"],
  addEditRoles: ["ADD_EDIT_DELETE_ROLES"],
  canUpdatePermissions: ["UPDATE_PERMISSIONS"],
  updateServerConfig: ["UPDATE_SERVERCONFIG"],
  // UPDATE_SERVERCONFIG on the default tenant only.
  showServerConfigEnvProperties: ["UPDATE_SERVERCONFIG"],
  // SUPERADMIN role on the default tenant; no PermissionType involved.
  showAddDeleteTenants: [],
  canShutdownKw: ["SHUTDOWN_KLAW"],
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
