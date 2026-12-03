import { useEffect, useRef, useState } from "react";
import { LogOut } from "lucide-react";
import { NavLink } from "react-router-dom";
import { useAuth } from "../lib/AuthContext";
import type { Me } from "../lib/auth";
import {
  githubAccessHrefForOwners,
  listAdminOwners,
  ownersWithGitHubAccess,
} from "../lib/ownerGitHubAccessApi";
import { GitHubMarkIcon, SignInIcon } from "./icons";

const accountMenuItemClass =
  "flex w-full items-center gap-2.5 px-3 py-2 text-left text-muted-foreground hover:bg-muted hover:text-primary";
const accountMenuItemActiveClass =
  "flex w-full items-center gap-2.5 px-3 py-2 text-left bg-muted text-primary";
const accountMenuIconClass = "h-4 w-4 shrink-0";

/**
 * Lightweight account chrome for PublicLayout: guests Sign in; authenticated users with
 * GitHub-access capability get GitHub access + Sign out (no admin Collect/Badges chrome).
 */
export function PublicAccountMenu() {
  const { me, loading, logout } = useAuth();
  const [githubAccessHref, setGithubAccessHref] = useState<string | null>(null);

  useEffect(() => {
    // Unauthenticated chrome ignores this href; skip sync setState resets (react-hooks/set-state-in-effect).
    if (loading || !me.authenticated) {
      return;
    }
    let cancelled = false;
    void listAdminOwners()
      .then((owners) => {
        /* v8 ignore next */
        if (cancelled) return;
        const href = githubAccessHrefForOwners(ownersWithGitHubAccess(owners));
        setGithubAccessHref(href ?? "/admin/github-access");
      })
      .catch(() => {
        /* v8 ignore next */
        if (cancelled) return;
        setGithubAccessHref("/admin/github-access");
      });
    return () => {
      cancelled = true;
    };
  }, [loading, me.authenticated, me.userId]);

  // While auth resolves, keep the guest Sign-in control (public chrome must not flash “…”).
  if (loading || !me.authenticated) {
    return (
      <a
        href={me.loginUrl || "/login"}
        aria-label="Sign in"
        className="flex h-8 w-8 items-center justify-center rounded-full text-muted-foreground hover:bg-muted hover:text-foreground"
      >
        <SignInIcon className="h-6 w-6" />
      </a>
    );
  }

  // Non-admin authenticated without GitHub-access capability: keep a simple Sign out menu.
  return (
    <CompactAccountMenu
      me={me}
      githubAccessHref={githubAccessHref}
      onLogout={() => void logout()}
    />
  );
}

function CompactAccountMenu({
  me,
  githubAccessHref,
  onLogout,
}: {
  me: Me;
  githubAccessHref: string | null;
  onLogout: () => void;
}) {
  const [open, setOpen] = useState(false);
  const rootRef = useRef<HTMLDivElement>(null);
  const identity = me.displayName?.trim() || me.userId || "Account";
  const initial = identity.charAt(0).toUpperCase();
  const closeMenu = () => setOpen(false);

  useEffect(() => {
    if (!open) {
      return;
    }
    function onPointerDown(event: MouseEvent) {
      if (!rootRef.current?.contains(event.target as Node)) {
        setOpen(false);
      }
    }
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        setOpen(false);
      }
    }
    document.addEventListener("mousedown", onPointerDown);
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("mousedown", onPointerDown);
      document.removeEventListener("keydown", onKeyDown);
    };
  }, [open]);

  return (
    <div className="relative shrink-0" ref={rootRef}>
      <button
        type="button"
        className="flex h-8 w-8 items-center justify-center rounded-full bg-muted text-sm font-medium text-foreground hover:bg-muted/80"
        aria-expanded={open}
        aria-haspopup="menu"
        aria-label="Account menu"
        onClick={() => setOpen((value) => !value)}
      >
        {initial}
      </button>
      {open && (
        <div
          role="menu"
          className="absolute right-0 z-50 mt-2 w-56 overflow-hidden rounded-md border bg-card text-sm shadow-md"
        >
          <div className="border-b px-3 py-2.5">
            <div className="font-medium text-foreground">{identity}</div>
          </div>
          <NavLink
            to={githubAccessHref || "/admin/github-access"}
            role="menuitem"
            className={({ isActive }) =>
              isActive ? accountMenuItemActiveClass : accountMenuItemClass
            }
            onClick={closeMenu}
          >
            <GitHubMarkIcon className={accountMenuIconClass} />
            GitHub access
          </NavLink>
          <div className="border-t">
            <button
              type="button"
              role="menuitem"
              className={accountMenuItemClass}
              onClick={() => {
                closeMenu();
                onLogout();
              }}
            >
              <LogOut className={accountMenuIconClass} aria-hidden="true" />
              Sign out
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
