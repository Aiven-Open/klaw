import { mockAuthUser } from "src/services/test-utils/mock-auth";
import { ClustersPage } from "src/app/pages/configuration/clusters";
import { customRender } from "src/services/test-utils/render-with-wrappers";
import { cleanup, screen } from "@testing-library/react";

jest.mock("src/app/context-provider/AuthProvider");

// default mock user for all renders; individual blocks override via mockAuthUser(...)
mockAuthUser();

describe("ClustersPage", () => {
  afterEach(() => {
    jest.resetAllMocks();
    cleanup();
  });

  it('renders "Add new cluster" button when addDeleteEditClusters permission is true', () => {
    mockAuthUser({
      isSuperAdminUser: false,
      permissions: { addDeleteEditClusters: true },
    });
    customRender(<ClustersPage />, {
      memoryRouter: true,
      queryClient: true,
      aquariumContext: true,
    });

    const button = screen.getByRole("button", { name: "Add new cluster" });
    expect(button).toBeVisible();
  });

  it('does not render "Add new cluster" button when addDeleteEditClusters permission is false', () => {
    mockAuthUser({
      isSuperAdminUser: false,
      permissions: { addDeleteEditClusters: false },
    });
    customRender(<ClustersPage />, {
      memoryRouter: true,
      queryClient: true,
      aquariumContext: true,
    });

    const button = screen.queryByRole("button", { name: "Add new cluster" });
    expect(button).toBeNull();
  });
});
