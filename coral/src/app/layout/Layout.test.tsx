import { mockAuthUser } from "src/services/test-utils/mock-auth";
import { cleanup, screen, within } from "@testing-library/react";
import Layout from "src/app/layout/Layout";
import { customRender } from "src/services/test-utils/render-with-wrappers";
import { tabThroughForward } from "src/services/test-utils/tabbing";

// Non-superadmin user with the permissions that make the gated nav items and
// the "Request a new" dropdown (<Can permission="requestItems">) visible.
jest.mock("src/app/context-provider/AuthProvider");

mockAuthUser({
  isSuperAdminUser: false,
  permissions: {
    viewTopics: true,
    viewKafkaConnect: true,
    requestItems: true,
    approveAtleastOneRequest: true,
  },
});

const mockGetRequestsStatistics = jest.fn();
const mockGetRequestsWaitingForApproval = jest.fn();
jest.mock("src/domain/requests/requests-api.ts", () => ({
  getRequestsStatistics: () => mockGetRequestsStatistics(),
  getRequestsWaitingForApproval: () => mockGetRequestsWaitingForApproval(),
}));

const isFeatureFlagActiveMock = jest.fn();

jest.mock("src/services/feature-flags/utils", () => ({
  isFeatureFlagActive: () => isFeatureFlagActiveMock(),
}));

const mockToast = jest.fn();
const mockDismiss = jest.fn();

jest.mock("@aivenio/aquarium", () => ({
  ...jest.requireActual("@aivenio/aquarium"),
  useToastContext: () => [mockToast, mockDismiss],
}));

describe("Layout.tsx", () => {
  isFeatureFlagActiveMock.mockReturnValue(true);

  describe("renders the layout component with all needed elements", () => {
    beforeAll(() => {
      mockGetRequestsStatistics.mockResolvedValue([]);
      mockGetRequestsWaitingForApproval.mockResolvedValue([]);
      customRender(<Layout />, {
        browserRouter: true,
        queryClient: true,
        aquariumContext: true,
      });
    });

    afterAll(() => {
      cleanup();
      jest.resetAllMocks();
    });

    it("renders a button to skip to main content for assistive technology", () => {
      const skipLink = screen.getByRole("button", {
        name: "Skip to main content",
      });

      expect(skipLink).toBeEnabled();
    });

    it("renders the header", () => {
      const header = screen.getByRole("banner");
      expect(header).toBeVisible();
    });

    it("renders the main navigation", () => {
      const nav = screen.getByRole("navigation", { name: "Main navigation" });
      expect(nav).toBeVisible();
    });
  });

  describe("enables user to navigate all navigation element with keyboard", () => {
    beforeEach(() => {
      mockGetRequestsStatistics.mockResolvedValue([]);
      mockGetRequestsWaitingForApproval.mockResolvedValue([]);
      customRender(<Layout />, {
        memoryRouter: true,
        queryClient: true,
        aquariumContext: true,
      });
    });

    afterEach(() => {
      cleanup();
      jest.resetAllMocks();
    });

    it("sets focus on the skip link when user tabs the first time", async () => {
      const skipLink = screen.getByRole("button", {
        name: "Skip to main content",
      });

      expect(skipLink).not.toHaveFocus();
      await tabThroughForward(1);

      expect(skipLink).toHaveFocus();
    });

    it("sets focus on the link to the Klaw homepage if user tabs 2 times", async () => {
      const homeLink = screen.getByRole("link", { name: "Klaw homepage" });
      expect(homeLink).not.toHaveFocus();

      await tabThroughForward(2);

      expect(homeLink).toHaveFocus();
    });

    it("sets focus on the Create a new entity dropdown of the quick link navigation if user tabs 3 times", async () => {
      const dropdown = screen.getByRole("button", {
        name: "Request a new",
      });

      expect(dropdown).not.toHaveFocus();
      await tabThroughForward(3);

      expect(dropdown).toHaveFocus();
    });

    it("sets focus on the first element of the quick link navigation if user tabs 4 times", async () => {
      const quickLinks = screen.getByRole("navigation", {
        name: "Quick links",
      });
      const firstItem = within(quickLinks).getAllByRole("button")[0];

      expect(firstItem).not.toHaveFocus();
      await tabThroughForward(4);

      expect(firstItem).toHaveFocus();
    });
  });
});
