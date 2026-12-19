import {
  useAuthenticatedUser,
  usePermission,
  usePermissions,
} from "src/app/context-provider/AuthProvider";
import { testAuthUser } from "src/domain/auth-user/auth-user-test-helper";
import type {
  AuthUser,
  Permission,
} from "src/domain/auth-user/auth-user-types";

/**
 * Typesafe mock for the auth hooks (useAuthenticatedUser / usePermissions /
 * usePermission). The auth/permission layer itself is covered by
 * AuthProvider.test.tsx, so tests can rely on this helper for a consistent,
 * type-checked user+permissions setup.
 *
 * Each test file must still declare `jest.mock("src/app/context-provider/AuthProvider");`
 * itself (hoisted by jest)!
 */

type MockAuthOverrides = Partial<Omit<AuthUser, "permissions">> & {
  permissions?: Partial<Record<Permission, boolean>>;
  isSuperAdminUser?: boolean;
};

/** A full mock user incl. permissions and the derived role flag (mock data shape). */
type MockAuthUser = AuthUser & { isSuperAdminUser: boolean };

/** Build a mock user object; defaults to testAuthUser, all permissions false. */
const createMockAuthUser = (
  overrides: MockAuthOverrides = {}
): MockAuthUser => {
  const { permissions, isSuperAdminUser, ...user } = overrides;
  return {
    ...testAuthUser,
    ...user,
    permissions: { ...testAuthUser.permissions, ...permissions },
    isSuperAdminUser: isSuperAdminUser ?? false,
  };
};

const mockUseAuthenticatedUser = useAuthenticatedUser as jest.MockedFunction<
  typeof useAuthenticatedUser
>;
const mockUsePermissions = usePermissions as jest.MockedFunction<
  typeof usePermissions
>;
const mockUsePermission = usePermission as jest.MockedFunction<
  typeof usePermission
>;

// fail early with a clear message if the importing test file forgot to mock
// the AuthProvider module (then these are the real hooks, not mocks)
for (const [name, fn] of [
  ["useAuthenticatedUser", mockUseAuthenticatedUser],
  ["usePermissions", mockUsePermissions],
  ["usePermission", mockUsePermission],
] as const) {
  if (!jest.isMockFunction(fn)) {
    throw new Error(
      `mock-auth: ${name} is not a mock. Add jest.mock("src/app/context-provider/AuthProvider") to this test file.`
    );
  }
}

/**
 * Set the mocked auth hooks. Defaults: testAuthUser, all permissions false.
 * Accepts the same shape the old inline mocks used, e.g.
 * `mockAuthUser({ ...testAuthUser, isSuperAdminUser: false, permissions: { ... } })`.
 */
let currentMockUser: MockAuthUser = createMockAuthUser();

const applyMockUser = (user: MockAuthUser): void => {
  const { permissions, isSuperAdminUser, ...userFields } = user;
  mockUseAuthenticatedUser.mockReturnValue({ ...userFields, isSuperAdminUser });
  mockUsePermissions.mockReturnValue(permissions);
  mockUsePermission.mockImplementation((key) => permissions[key]);
};

// Re-apply before each test: many suites call jest.resetAllMocks(), which
// wipes mock return values/implementations.
beforeEach(() => applyMockUser(currentMockUser));

const mockAuthUser = (overrides: MockAuthOverrides = {}): void => {
  currentMockUser = createMockAuthUser(overrides);
  applyMockUser(currentMockUser);
};

export { mockAuthUser, createMockAuthUser };
export type { MockAuthOverrides, MockAuthUser };
