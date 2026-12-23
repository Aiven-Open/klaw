import { mockAuthUser } from "src/services/test-utils/mock-auth";
import { cleanup, render, screen } from "@testing-library/react";
import Can from "src/app/components/Can";

jest.mock("src/app/context-provider/AuthProvider");

// default mock user for all renders; individual blocks override via mockAuthUser(...)
mockAuthUser();

describe("Can", () => {
  afterEach(() => {
    jest.resetAllMocks();
    cleanup();
  });

  it("renders children when permission is true", () => {
    mockAuthUser({
      permissions: { approveDeclineTopics: true },
    });

    render(
      <Can permission="approveDeclineTopics">
        <div data-testid="child-component">Child Component</div>
      </Can>
    );

    expect(screen.getByTestId("child-component")).toBeInTheDocument();
  });

  it("renders nothing when permission is false and no fallback is provided", () => {
    mockAuthUser({
      permissions: { approveDeclineTopics: false },
    });

    render(
      <Can permission="approveDeclineTopics">
        <div data-testid="child-component">Child Component</div>
      </Can>
    );

    expect(screen.queryByTestId("child-component")).not.toBeInTheDocument();
  });

  it("renders fallback when permission is false and fallback is provided", () => {
    mockAuthUser({
      permissions: { approveDeclineTopics: false },
    });

    render(
      <Can
        permission="approveDeclineTopics"
        fallback={<div data-testid="fallback">Fallback</div>}
      >
        <div data-testid="child-component">Child Component</div>
      </Can>
    );

    expect(screen.queryByTestId("child-component")).not.toBeInTheDocument();
    expect(screen.getByTestId("fallback")).toBeInTheDocument();
  });
});
