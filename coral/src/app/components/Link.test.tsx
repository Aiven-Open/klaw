import { cleanup, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useLocation } from "react-router-dom";
import { Link } from "src/app/components/Link";
import { customRender } from "src/services/test-utils/render-with-wrappers";
import { mockIntersectionObserver } from "src/services/test-utils/mock-intersection-observer";

const testTo = "/test/url";
const testText = "My nice link";

function LocationDisplay() {
  const location = useLocation();
  return <div data-testid="location">{location.pathname}</div>;
}

describe("Link.Button", () => {
  mockIntersectionObserver();

  afterEach(cleanup);

  it("renders a link and resolves `to` into the href attribute", () => {
    customRender(<Link.Button to={testTo}>{testText}</Link.Button>, {
      memoryRouter: true,
      customRoutePath: "/start",
    });

    const link = screen.getByRole("link", { name: testText });
    expect(link).toBeVisible();
    expect(link).toHaveAttribute("href", testTo);
  });

  it("navigates client-side via react-router when `to` is used", async () => {
    const user = userEvent.setup();
    customRender(
      <>
        <Link.Button to={testTo}>{testText}</Link.Button>
        <LocationDisplay />
      </>,
      { memoryRouter: true, customRoutePath: "/start" }
    );

    expect(screen.getByTestId("location")).toHaveTextContent("/start");
    await user.click(screen.getByRole("link", { name: testText }));
    expect(screen.getByTestId("location")).toHaveTextContent(testTo);
  });

  it("does not intercept clicks when only `href` is given (plain DS behavior)", async () => {
    const user = userEvent.setup();
    // jsdom cannot perform real navigations and logs "Not implemented" on click
    const consoleError = jest
      .spyOn(console, "error")
      .mockImplementation(() => {});
    let defaultPrevented: boolean | undefined;
    customRender(
      <>
        <Link.Button
          href="#docs"
          onClick={(event) => {
            defaultPrevented = event.defaultPrevented;
          }}
        >
          {testText}
        </Link.Button>
        <LocationDisplay />
      </>,
      { memoryRouter: true, customRoutePath: "/start" }
    );

    const link = screen.getByRole("link", { name: testText });
    // useHref resolves the hash against the current route
    expect(link).toHaveAttribute("href", "/start#docs");
    await user.click(link);
    // native navigation was NOT prevented -> no client-side routing for plain href
    expect(defaultPrevented).toBe(false);
    expect(screen.getByTestId("location")).toHaveTextContent("/start");
    consoleError.mockRestore();
  });

  it("calls a passed onClick handler and still router-navigates with `to`", async () => {
    const user = userEvent.setup();
    const onClick = jest.fn();
    customRender(
      <>
        <Link.Button to={testTo} onClick={onClick}>
          {testText}
        </Link.Button>
        <LocationDisplay />
      </>,
      { memoryRouter: true, customRoutePath: "/start" }
    );

    await user.click(screen.getByRole("link", { name: testText }));
    expect(onClick).toHaveBeenCalledTimes(1);
    expect(screen.getByTestId("location")).toHaveTextContent(testTo);
  });

  it("does not router-navigate when onClick called preventDefault", async () => {
    const user = userEvent.setup();
    customRender(
      <>
        <Link.Button to={testTo} onClick={(event) => event.preventDefault()}>
          {testText}
        </Link.Button>
        <LocationDisplay />
      </>,
      { memoryRouter: true, customRoutePath: "/start" }
    );

    await user.click(screen.getByRole("link", { name: testText }));
    expect(screen.getByTestId("location")).toHaveTextContent("/start");
  });

  it("renders a disabled link button without href", () => {
    customRender(
      <Link.Button to={testTo} disabled={true}>
        {testText}
      </Link.Button>,
      { memoryRouter: true, customRoutePath: "/start" }
    );

    const link = screen.getByRole("link", { name: testText });
    expect(link).toBeDisabled();
    expect(link).not.toHaveAttribute("href");
    expect(link).toHaveAttribute("aria-disabled", "true");
  });

  it("passes kind through to the DS button styling", () => {
    customRender(
      <Link.Button to={testTo} kind={"secondary"}>
        {testText}
      </Link.Button>,
      { memoryRouter: true, customRoutePath: "/start" }
    );

    expect(screen.getByRole("link", { name: testText })).toBeVisible();
  });
});

describe("Link", () => {
  mockIntersectionObserver();

  afterEach(cleanup);

  it("navigates client-side when `to` is used", async () => {
    const user = userEvent.setup();
    customRender(
      <>
        <Link to={testTo}>{testText}</Link>
        <LocationDisplay />
      </>,
      { memoryRouter: true, customRoutePath: "/start" }
    );

    await user.click(screen.getByRole("link", { name: testText }));
    expect(screen.getByTestId("location")).toHaveTextContent(testTo);
  });
});
