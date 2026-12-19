import {
  getAuth,
  logoutUser,
  isSuperAdmin,
} from "src/domain/auth-user/auth-user-api";
import {
  AuthenticatedUser,
  AuthUser,
  Permission,
} from "src/domain/auth-user/auth-user-types";

export { getAuth, logoutUser, isSuperAdmin };
export type { AuthUser, AuthenticatedUser, Permission };
