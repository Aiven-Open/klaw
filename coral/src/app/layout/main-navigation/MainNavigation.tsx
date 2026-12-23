import { Box, Card, Divider } from "@aivenio/aquarium";
import add from "@aivenio/aquarium/dist/src/icons/add";
import codeBlock from "@aivenio/aquarium/dist/src/icons/codeBlock";
import database from "@aivenio/aquarium/dist/src/icons/database";
import dataflow02 from "@aivenio/aquarium/dist/src/icons/dataflow02";
import list from "@aivenio/aquarium/dist/src/icons/list";
import person from "@aivenio/aquarium/dist/src/icons/person";
import settings from "@aivenio/aquarium/dist/src/icons/settings";
import swapHorizontal from "@aivenio/aquarium/dist/src/icons/swapHorizontal";
import tickCircle from "@aivenio/aquarium/dist/src/icons/tickCircle";
import { useState } from "react";
import { useLocation } from "react-router-dom";
import {
  useAuthenticatedUser,
  usePermissions,
} from "src/app/context-provider/AuthProvider";
import { TeamInfo } from "src/app/features/team-info/TeamInfo";
import { usePendingRequests } from "src/app/hooks/usePendingRequests";
import MainNavigationLink from "src/app/layout/main-navigation/MainNavigationLink";
import MainNavigationSubmenuList from "src/app/layout/main-navigation/MainNavigationSubmenuList";
import { Routes } from "src/services/router-utils/types";
import {
  GUARDED_NAV_ITEMS,
  type GuardedNavItem,
} from "src/services/router-utils/guarded-routes";

// Icons for GUARDED_NAV_ITEMS, keyed by path (guarded-routes.ts stays
// JSX-free so the playwright package can import it; icons are attached here).
const GUARDED_NAV_ICONS: Record<GuardedNavItem["path"], typeof tickCircle> = {
  [Routes.TOPICS]: codeBlock,
  [Routes.CONNECTORS]: dataflow02,
  [Routes.APPROVALS]: tickCircle,
  [Routes.REQUESTS]: add,
};

function MainNavigation() {
  const { pathname } = useLocation();
  const { TOTAL_NOTIFICATIONS } = usePendingRequests();
  const { isSuperAdminUser } = useAuthenticatedUser();
  const permissions = usePermissions();
  const [hideFeedbackForm, setHideFeedbackForm] = useState(
    Boolean(localStorage.getItem("hideFeedbackForm"))
  );

  // Superadmins get the Synchronize submenu / Angular admin pages instead of
  // the request-related nav (interim role-based handling).
  const showNavigationForSuperAdmin = isSuperAdminUser;

  return (
    <Box
      component={"nav"}
      backgroundColor={"grey-0"}
      aria-label={"Main navigation"}
      width={"full"}
      minHeight={"full"}
      paddingTop={"l2"}
    >
      <Box paddingX={"l3"}>
        <TeamInfo />
      </Box>
      <Box aria-hidden={"true"} paddingTop={"l1"} paddingBottom={"l2"}>
        <Divider direction="horizontal" size={2} />
      </Box>
      <ul>
        <li>
          <MainNavigationLink
            icon={database}
            to={Routes.DASHBOARD}
            linkText={"Dashboard"}
            active={pathname === Routes.DASHBOARD}
          />
        </li>
        {GUARDED_NAV_ITEMS.map((item) => {
          // Permission-gated; items flagged hideForSuperAdmin (request/approval
          // queues) are additionally hidden for superadmins, who get the
          // Synchronize submenu instead.
          if (
            (showNavigationForSuperAdmin && item.hideForSuperAdmin) ||
            !permissions[item.permission]
          ) {
            return null;
          }
          return (
            <li key={item.path}>
              <MainNavigationLink
                icon={GUARDED_NAV_ICONS[item.path]}
                to={item.path}
                linkText={item.linkText}
                active={
                  pathname.startsWith(item.path) ||
                  // detail pages: /topic/..., /connector/...
                  (item.path === Routes.TOPICS &&
                    pathname.startsWith("/topic")) ||
                  (item.path === Routes.CONNECTORS &&
                    pathname.startsWith("/connector"))
                }
                {...(item.path === Routes.APPROVALS
                  ? { notifications: TOTAL_NOTIFICATIONS }
                  : {})}
              />
            </li>
          );
        })}
        <li>
          <MainNavigationLink
            icon={list}
            to={Routes.ACTIVITY_LOG}
            linkText={"Activity log"}
            active={pathname.startsWith(Routes.ACTIVITY_LOG)}
          />
        </li>
        {showNavigationForSuperAdmin && (
          <li>
            <MainNavigationSubmenuList
              icon={swapHorizontal}
              text={"Synchronize"}
              defaultExpanded={false}
            >
              <MainNavigationLink
                to={"/synchronizeTopics"}
                linkText={"Topics from cluster"}
              />
              <MainNavigationLink
                to={"/synchronizeAcls"}
                linkText={"Acls from cluster"}
              />
              <MainNavigationLink
                to={"/syncBackTopics"}
                linkText={"Topics to cluster"}
              />
              <MainNavigationLink
                to={"/syncBackAcls"}
                linkText={"Acls to cluster"}
              />
              <MainNavigationLink
                to={"/synchronizeSchemas"}
                linkText={"Schemas from cluster"}
              />
              <MainNavigationLink
                to={"/syncBackSchemas"}
                linkText={"Schemas to cluster"}
              />
              <MainNavigationLink
                to={"/syncConnectors"}
                linkText={"Connectors from cluster"}
              />
              <MainNavigationLink
                to={"/manageConnectors"}
                linkText={"Manage Connectors"}
              />
            </MainNavigationSubmenuList>
          </li>
        )}
        <Box aria-hidden={"true"} paddingTop={"l1"} paddingBottom={"l2"}>
          <Divider direction="horizontal" size={2} />
        </Box>
        <li>
          <MainNavigationSubmenuList
            icon={settings}
            text={"Configuration overview"}
            defaultExpanded={pathname.startsWith(Routes.CONFIGURATION)}
          >
            <MainNavigationLink
              to={Routes.USERS}
              linkText={"Users"}
              active={pathname.startsWith(Routes.USERS)}
            />
            <MainNavigationLink
              to={Routes.TEAMS}
              linkText={"Teams"}
              active={pathname.startsWith(Routes.TEAMS)}
            />
            {showNavigationForSuperAdmin && (
              <MainNavigationLink linkText={"Tenants"} to={"/tenants"} />
            )}
            {showNavigationForSuperAdmin && (
              <MainNavigationLink
                linkText={"Approve user request"}
                to={"/execUsers"}
              />
            )}
            {showNavigationForSuperAdmin && (
              <MainNavigationLink linkText={"Roles"} to={"/roles"} />
            )}
            {showNavigationForSuperAdmin && (
              <MainNavigationLink
                linkText={"Permissions"}
                to={"/permissions"}
              />
            )}
            <MainNavigationLink
              to={Routes.ENVIRONMENTS}
              linkText={"Environments"}
              active={pathname.startsWith(Routes.ENVIRONMENTS)}
            />
            <MainNavigationLink
              to={Routes.CLUSTERS}
              linkText={"Clusters"}
              active={pathname.startsWith(Routes.CLUSTERS)}
            />
          </MainNavigationSubmenuList>
        </li>
        <li>
          <MainNavigationSubmenuList
            icon={person}
            text={"User information"}
            defaultExpanded={pathname.startsWith(Routes.USER_INFORMATION)}
          >
            <MainNavigationLink
              to={Routes.USER_PROFILE}
              linkText={"User profile"}
              active={pathname.startsWith(Routes.USER_PROFILE)}
            />
            <MainNavigationLink
              to={Routes.USER_CHANGE_PASSWORD}
              linkText={"Change password"}
              active={pathname.startsWith(Routes.USER_CHANGE_PASSWORD)}
            />
            <MainNavigationLink
              to={Routes.USER_TENANT_INFO}
              linkText={"Tenant information"}
              active={pathname.startsWith(Routes.USER_TENANT_INFO)}
            />
          </MainNavigationSubmenuList>
        </li>
      </ul>
      {!hideFeedbackForm && (
        <Box.Flex padding={"l2"}>
          <Card
            primaryAction={{
              href: "https://forms.gle/F2Pi8aanWeJPDPLT8",
              text: "Submit feedback",
            }}
            secondaryAction={{
              onClick: () => {
                setHideFeedbackForm(true);
                localStorage.setItem("hideFeedbackForm", "true");
              },
              text: "Dismiss",
            }}
            title="Tell us what you think!"
          >
            We are constantly improving Klaw and would love to hear your
            feedback. Please take a moment to fill out our feedback form.
          </Card>
        </Box.Flex>
      )}
    </Box>
  );
}

export default MainNavigation;
