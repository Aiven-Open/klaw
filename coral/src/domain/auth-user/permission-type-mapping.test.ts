import { testAuthUser } from "src/domain/auth-user/auth-user-test-helper";
import {
  PERMISSION_TYPE_MAPPING,
  UNMAPPED_PERMISSION_TYPES,
} from "src/domain/auth-user/permission-type-mapping";
// Generated from core/.../PermissionType.java by
// `pnpm generate:permission-types` (CI fails if the generated file is stale).
import { PERMISSION_TYPES } from "src/domain/auth-user/permission-types.generated";

/**
 * No-drift test: the frontend permission model must cover every
 * backend PermissionType enum constant. If this test fails because a new
 * constant appeared in PermissionType.java, regenerate
 * permission-types.generated.ts, then add the constant to
 * PERMISSION_TYPE_MAPPING (if a frontend flag should consume it) or to
 * UNMAPPED_PERMISSION_TYPES (if it stays backend-only) in
 * permission-type-mapping.ts.
 */
const enumConstants = [...PERMISSION_TYPES];
const mappedConstants = Object.values(PERMISSION_TYPE_MAPPING).flatMap(
  (source) => source.types
);

describe("permission-type-mapping (no-drift from backend PermissionType)", () => {
  it("has generated PermissionType constants", () => {
    expect(enumConstants.length).toBeGreaterThan(0);
  });

  it("covers every backend PermissionType (mapped or explicitly unmapped)", () => {
    // Some PermissionTypes intentionally feed several flags (e.g.
    // APPROVE_TOPICS -> approveDeclineTopics and approveAtleastOneRequest),
    // so compare as sets, not multisets.
    expect(new Set(mappedConstants)).toEqual(
      new Set(
        [...enumConstants].filter((c) => !UNMAPPED_PERMISSION_TYPES.includes(c))
      )
    );
    expect(new Set([...mappedConstants, ...UNMAPPED_PERMISSION_TYPES])).toEqual(
      new Set(enumConstants)
    );
  });

  it("references only real enum constants, with no mapped/unmapped overlap", () => {
    const enumSet = new Set(enumConstants);
    for (const constant of [...mappedConstants, ...UNMAPPED_PERMISSION_TYPES]) {
      expect(enumSet.has(constant)).toBe(true);
    }
    expect(
      mappedConstants.filter((c) => UNMAPPED_PERMISSION_TYPES.includes(c))
    ).toEqual([]);
    expect(new Set(UNMAPPED_PERMISSION_TYPES).size).toBe(
      UNMAPPED_PERMISSION_TYPES.length
    );
  });

  it("has a mapping entry for every frontend Permission flag", () => {
    const frontendFlags = Object.keys(testAuthUser.permissions).sort();
    expect(Object.keys(PERMISSION_TYPE_MAPPING).sort()).toEqual(frontendFlags);
  });

  it("states the combination semantics explicitly (any vs all)", () => {
    // AND-combinations must be marked "all", everything else "any";
    // syncTopicsAcls is the only AND flag in UtilControllerService.getAuth()
    for (const [flag, source] of Object.entries(PERMISSION_TYPE_MAPPING)) {
      if (source.types.length > 1) {
        expect(["any", "all"]).toContain(source.combine);
      }
      expect(source.combine).toBe(flag === "syncTopicsAcls" ? "all" : "any");
    }
  });
});
