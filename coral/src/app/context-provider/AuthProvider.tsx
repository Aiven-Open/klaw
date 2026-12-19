import { createContext, ReactNode, useContext, useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import {
  AuthenticatedUser,
  AuthUser,
  getAuth,
  isSuperAdmin,
  Permission,
} from "src/domain/auth-user";
import { BasePage } from "src/app/layout/page/BasePage";
import { Box, Icon } from "@aivenio/aquarium";
import loading from "@aivenio/aquarium/icons/loading";

/** We don't do Authentication on Corals side
 * at the moment, so we only have a AuthUser
 * in the context
 * */
const defaultAuthUser: AuthUser = {
  username: "",
  userrole: "",
  teamname: "",
  teamId: "",
  canSwitchTeams: "",
  totalTeamTopics: 0,
  totalOrgTopics: 0,
  permissions: {
    canShutdownKw: false,
    canUpdatePermissions: false,
    addEditRoles: false,
    viewTopics: false,
    requestItems: false,
    viewKafkaConnect: false,
    syncBackTopics: false,
    syncBackSchemas: false,
    syncBackAcls: false,
    updateServerConfig: false,
    showServerConfigEnvProperties: false,
    addUser: false,
    addTeams: false,
    syncTopicsAcls: false,
    syncConnectors: false,
    manageConnectors: false,
    syncSchemas: false,
    approveAtleastOneRequest: false,
    approveDeclineTopics: false,
    approveDeclineOperationalReqs: false,
    approveDeclineSubscriptions: false,
    approveDeclineSchemas: false,
    approveDeclineConnectors: false,
    showAddDeleteTenants: false,
    addDeleteEditClusters: false,
    addDeleteEditEnvs: false,
  },
};

/** User-facing shape: the authenticated user WITHOUT permissions (those go
 *  through usePermission/usePermissions only), plus the derived role flag. */
type AuthenticatedUserContext = AuthenticatedUser & {
  isSuperAdminUser: boolean;
};

const toAuthenticatedUser = (authUser: AuthUser): AuthenticatedUserContext => {
  const { permissions: _permissions, ...user } = authUser;
  return { ...user, isSuperAdminUser: isSuperAdmin(authUser) };
};

const AuthContext = createContext<AuthUser>(defaultAuthUser);
// separate context so consumers of the user object don't re-render on
// permission-only changes and vice versa
const AuthenticatedUserContext = createContext<AuthenticatedUserContext>(
  toAuthenticatedUser(defaultAuthUser)
);

/** Pure context read — the derived user is computed once in AuthProvider,
 * so the returned object keeps a stable identity across renders. */
const useAuthenticatedUser = (): AuthenticatedUserContext =>
  useContext(AuthenticatedUserContext);

/** The full permission map, only for dynamic keys (e.g. mapping over
 *  GUARDED_NAV_ITEMS). Static keys: use usePermission(). */
const usePermissions = (): Record<Permission, boolean> =>
  useContext(AuthContext).permissions;

/** Boolean check for ONE permission key, the only way to read a
 *  permission with a static key (components: <Can permission="...">). */
const usePermission = (permission: Permission): boolean =>
  usePermissions()[permission];

const AuthProvider = ({ children }: { children: ReactNode }) => {
  const { data: authUser, isLoading } = useQuery<AuthUser | undefined>(
    ["user-getAuth-data"],
    getAuth
  );

  // derived once per authUser change (react-query keeps authUser referentially
  // stable), not on every render of every consumer
  const authenticatedUser = useMemo<AuthenticatedUserContext>(
    () => toAuthenticatedUser(authUser ?? defaultAuthUser),
    [authUser]
  );

  if (!isLoading && authUser) {
    return (
      <AuthenticatedUserContext.Provider value={authenticatedUser}>
        <AuthContext.Provider value={authUser}>{children}</AuthContext.Provider>
      </AuthenticatedUserContext.Provider>
    );
  }

  return (
    <BasePage
      content={
        <Box paddingTop={"l2"} display={"flex"} justifyContent={"center"}>
          <div className={"visually-hidden"}>Loading Klaw</div>
          <Icon icon={loading} fontSize={"30px"} />
        </Box>
      }
    />
  );
};

export { useAuthenticatedUser, usePermissions, usePermission, AuthProvider };
export type { AuthenticatedUserContext };
