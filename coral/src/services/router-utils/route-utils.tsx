import { useToast } from "@aivenio/aquarium";
import { JSX, useEffect, useRef } from "react";
import { Navigate, RouteObject, useParams } from "react-router-dom";
import {
  useAuthenticatedUser,
  usePermission,
} from "src/app/context-provider/AuthProvider";
import {
  Routes,
  APPROVALS_TAB_ID_INTO_PATH,
  ApprovalsTabEnum,
  CONNECTOR_OVERVIEW_TAB_ID_INTO_PATH,
  ConnectorOverviewTabEnum,
  ENVIRONMENT_TAB_ID_INTO_PATH,
  EnvironmentsTabEnum,
  REQUESTS_TAB_ID_INTO_PATH,
  RequestsTabEnum,
  TOPIC_OVERVIEW_TAB_ID_INTO_PATH,
  TopicOverviewTabEnum,
} from "src/services/router-utils/types";
import { Permission } from "src/domain/auth-user/auth-user-types";
import { FeatureFlag } from "src/services/feature-flags/types";
import { isFeatureFlagActive } from "src/services/feature-flags/utils";
import NotFound from "src/app/pages/not-found";
import isString from "lodash/isString";

type FeatureFlagRouteArgs = {
  path: Routes;
  element: JSX.Element;
  featureFlag: FeatureFlag;
  redirectRouteWithoutFeatureFlag: Routes;
  children?: RouteObject[];
};

type PrivateRouteArgs = {
  path: Routes;
  element: JSX.Element;
  permission: Permission;
  redirectUnauthorized: Routes;
  redirectLabel: string;
  children?: RouteObject[];
};

type SuperadminRoute = {
  path: Routes;
  element: JSX.Element;
  redirect: string;
  children?: RouteObject[];
};

function isEnvironmentsTabEnum(value: unknown): value is EnvironmentsTabEnum {
  if (isString(value)) {
    return Object.prototype.hasOwnProperty.call(
      ENVIRONMENT_TAB_ID_INTO_PATH,
      value
    );
  }
  return false;
}
function isTopicsOverviewTabEnum(
  value: unknown
): value is TopicOverviewTabEnum {
  if (isString(value)) {
    return Object.prototype.hasOwnProperty.call(
      TOPIC_OVERVIEW_TAB_ID_INTO_PATH,
      value
    );
  }
  return false;
}

function isConnectorsOverviewTabEnum(
  value: unknown
): value is ConnectorOverviewTabEnum {
  if (isString(value)) {
    return Object.prototype.hasOwnProperty.call(
      CONNECTOR_OVERVIEW_TAB_ID_INTO_PATH,
      value
    );
  }
  return false;
}

function isRequestsTabEnum(value: unknown): value is RequestsTabEnum {
  if (isString(value)) {
    return Object.prototype.hasOwnProperty.call(
      REQUESTS_TAB_ID_INTO_PATH,
      value
    );
  }
  return false;
}

function isApprovalsTabEnum(value: unknown): value is ApprovalsTabEnum {
  if (isString(value)) {
    return Object.prototype.hasOwnProperty.call(
      APPROVALS_TAB_ID_INTO_PATH,
      value
    );
  }
  return false;
}
function createRouteBehindFeatureFlag({
  path,
  element,
  featureFlag,
  redirectRouteWithoutFeatureFlag,
  children,
}: FeatureFlagRouteArgs) {
  return {
    path: path,
    // if FEATURE_FLAG_<name> is not set to
    // true, we're not even rendering the page but
    // redirect user directly to /topics
    element: isFeatureFlagActive(featureFlag) ? (
      element
    ) : (
      <Navigate to={redirectRouteWithoutFeatureFlag} />
    ),
    ...(children && { children }),
  };
}

const PrivateRoute = ({
  children,
  permission,
  redirectUnauthorized,
  redirectLabel,
}: {
  children: React.ReactNode;
  permission: Permission;
  redirectUnauthorized: Routes;
  redirectLabel: string;
}) => {
  // static key -> usePermission, not usePermissions()
  const isAuthorized = usePermission(permission);
  const toast = useToast();
  // capture the full attempted URL at first render — by the time the effect
  // runs, <Navigate> may already have changed window.location
  const attemptedUrl = useRef(window.location.href).current;
  // StrictMode double-invokes effects in dev — toast only once per mount
  const toastShown = useRef(false);

  useEffect(() => {
    if (!isAuthorized && !toastShown.current) {
      toastShown.current = true;
      toast({
        message: `Not authorized to visit ${attemptedUrl} — redirected to ${redirectLabel}`,
        position: "bottom-left",
        variant: "danger",
      });
    }
  }, []);

  return isAuthorized ? (
    children
  ) : (
    <Navigate to={redirectUnauthorized} replace />
  );
};

function createPrivateRoute({
  path,
  element,
  permission,
  redirectUnauthorized,
  redirectLabel,
  children,
}: PrivateRouteArgs) {
  return {
    path: path,
    element: (
      <PrivateRoute
        permission={permission}
        redirectUnauthorized={redirectUnauthorized}
        redirectLabel={redirectLabel}
      >
        {element}
      </PrivateRoute>
    ),
    ...(children && { children }),
  };
}

const SuperadminRoute = ({
  children,
  redirectSuperAdmin,
  showNotFound,
  removeChildren,
}: {
  children: React.ReactNode;
  redirectSuperAdmin: string;
  showNotFound?: boolean;
  removeChildren?: boolean;
}) => {
  // superadmin-only route: redirects superadmins to the Angular app (interim,
  // goes away when the Angular app is removed)
  const { isSuperAdminUser } = useAuthenticatedUser();
  const routeParams = useParams();

  const redirectStaticPart = redirectSuperAdmin.split(":")[0];
  const param = redirectSuperAdmin.split(":")[1];
  const redirectParam = routeParams[param] ? routeParams[param] : "";
  const redirectPath = `${redirectStaticPart}${redirectParam}`;

  useEffect(() => {
    if (isSuperAdminUser && !showNotFound) {
      window.location.replace(`${window.location.origin}${redirectPath}`);
    }
  });

  if (!isSuperAdminUser) {
    return children;
  }

  if (isSuperAdminUser && showNotFound) {
    return <NotFound />;
  }

  if (isSuperAdminUser && removeChildren) {
    return [];
  }

  return null;
};

type SuperadminRouteMap = {
  [Route in Routes]?: {
    route: Routes;
    redirect: string;
    showNotFound?: boolean;
    removeChildren?: boolean;
  };
};
function filteredRoutesForSuperAdmin(
  routes: Array<RouteObject>,
  redirectMap: SuperadminRouteMap
): Array<RouteObject> {
  return routes.map((route) => {
    const routePath = route.path as Routes;
    const redirect = redirectMap[routePath]?.redirect;

    if (route.children) {
      return {
        ...route,
        children: filteredRoutesForSuperAdmin(route.children, redirectMap),
        element:
          redirect !== undefined ? (
            <SuperadminRoute
              redirectSuperAdmin={redirect}
              showNotFound={redirectMap[routePath]?.showNotFound}
              removeChildren={redirectMap[routePath]?.removeChildren}
            >
              {route.element}
            </SuperadminRoute>
          ) : (
            route.element
          ),
      };
    } else {
      if (routePath !== undefined && redirect !== undefined) {
        return {
          ...route,
          element: (
            <SuperadminRoute
              redirectSuperAdmin={redirect}
              showNotFound={redirectMap[routePath]?.showNotFound}
            >
              {route.element}
            </SuperadminRoute>
          ),
        };
      } else {
        return route;
      }
    }
  });
}

export {
  PrivateRoute,
  createPrivateRoute,
  createRouteBehindFeatureFlag,
  filteredRoutesForSuperAdmin,
  isEnvironmentsTabEnum,
  isTopicsOverviewTabEnum,
  isConnectorsOverviewTabEnum,
  isRequestsTabEnum,
  isApprovalsTabEnum,
};
export type { SuperadminRouteMap };
