import { ReactNode } from "react";
import { usePermission } from "src/app/context-provider/AuthProvider";
import { Permission } from "src/domain/auth-user/auth-user-types";

type CanProps = {
  permission: Permission;
  children: ReactNode;
  /**
   * Rendered instead of children when the user lacks the permission.
   * E.g. a disabled button with a "requires X permission" hint. The
   * fallback should make the reason visible. Defaults to rendering nothing.
   */
  fallback?: ReactNode;
};

/**
 * Permission guard component, built on usePermission.
 * Use it for buttons and inline actions. Routes are guarded via
 * GUARDED_ROUTES + createPrivateRoute, nav via GUARDED_NAV_ITEMS.
 */
const Can = ({ permission, children, fallback = null }: CanProps) => {
  const isAuthorized = usePermission(permission);
  return <>{isAuthorized ? children : fallback}</>;
};

export default Can;
