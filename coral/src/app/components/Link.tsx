import {
  Button,
  Link as DsLink,
  type ButtonProps,
  type LinkProps as DsLinkProps,
} from "@aivenio/aquarium";
import type { ComponentType, MouseEvent, ReactNode } from "react";
import { useHref, useLinkClickHandler, type To } from "react-router-dom";

type Either<A, B> =
  | (A & { [K in keyof B]?: never })
  | (B & { [K in keyof A]?: never });

// `to` (with optional replace/state) makes the link router-aware
// `href` keeps the plain link behavior
type RouterLinkProps = { to: To; replace?: boolean; state?: unknown };
type HrefLinkProps = { href: string };

type LinkComponentProps<P> = Either<HrefLinkProps, RouterLinkProps> &
  Omit<P, "href" | "onClick"> & {
    onClick?: (event: MouseEvent<HTMLAnchorElement>) => void;
    children?: ReactNode;
  };

/**
 * Wraps the DS link component so it additionally
 * accepts `to` for client-side navigation via react-router.
 *
 * TODO: expose the remaining DS variants (Link.Button.Ghost/.Primary/...)
 * once we upgrade aquarium.
 */
function withRouterLink<P extends { href?: string }>(
  Component: ComponentType<
    P & { onClick?: (event: MouseEvent<HTMLAnchorElement>) => void }
  >
): ComponentType<LinkComponentProps<P>> {
  function RouterLink(props: LinkComponentProps<P>) {
    const { onClick, ...rest } = props;
    const hasTo = "to" in props;

    const to = (hasTo ? props.to : props.href) as To;

    const {
      to: _to,
      replace: _replace,
      state: _state,
      ...componentProps
    } = rest as typeof rest & RouterLinkProps;
    const resolvedHref = useHref(to);
    const handleRouterClick = useLinkClickHandler(to, {
      replace: hasTo ? props.replace : undefined,
      state: hasTo ? props.state : undefined,
    });

    return (
      <Component
        {...(componentProps as unknown as P)}
        href={resolvedHref}
        onClick={(event: MouseEvent<HTMLAnchorElement>) => {
          onClick?.(event);
          if (!event.defaultPrevented && hasTo) {
            handleRouterClick(event);
          }
        }}
      />
    );
  }
  return RouterLink as ComponentType<LinkComponentProps<P>>;
}

type LinkButtonProps = LinkComponentProps<
  DsLinkProps & Pick<ButtonProps, "kind" | "dense"> & { disabled?: boolean }
>;

const RouterAwareLinkButton = withRouterLink(DsLink.Button);

// Link.Button: router-aware DS link button. A disabled link cannot be a real
// <a>, so we render a disabled button with role="link" for assistive technology.
const LinkButton = (props: LinkButtonProps) => {
  if (props.disabled) {
    return (
      <Button
        role={"link"}
        aria-disabled={true}
        disabled={true}
        kind={props.kind}
      >
        {props.children}
      </Button>
    );
  }
  return <RouterAwareLinkButton {...props} />;
};

const Link = Object.assign(withRouterLink(DsLink), { Button: LinkButton });

export { Link };
