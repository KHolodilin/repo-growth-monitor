import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Layers, LogOut, Shield } from "lucide-react";
import { matchPath, NavLink, Outlet, useLocation } from "react-router-dom";
import { api, ApiError } from "../lib/api";
import { useAuth, useSignOut } from "../lib/AuthContext";
import { canMutate, mutationBlockedReason, type Me } from "../lib/auth";
import { DashboardViewContext } from "../lib/dashboardView";
import {
  githubAccessHrefForOwners,
  listAdminOwners,
  ownersWithGitHubAccess,
  type AdminOwner,
} from "../lib/ownerGitHubAccessApi";
import {
  collectButtonLabel,
  collectionInProgress,
  headerProgress,
  REPOSITORY_TRACKING_CHANGED,
  rowsForCollectTarget,
  type CollectScope,
  type ProgressRow,
} from "../lib/collectProgress";
import {
  collectionBlocked,
  loadGitHubAccess,
  tokenBanner,
  type GitHubAccess,
} from "../lib/githubAccess";
import { headerSchedule } from "../lib/setupChecklist";
import { formatSyncTime } from "../lib/utils";
import { RouteScroll } from "./RouteScroll";
import { GitHubMarkIcon, LogoMark } from "./icons";
import { SignInWithGitHubLink } from "./SignInWithGitHubLink";

type CollectionStatus = {
  lastSyncAt: string | null;
  repositories: ProgressRow[];
};

const PROJECT_GITHUB = "https://github.com/KHolodilin/repo-growth-monitor";

const accountMenuItemClass =
  "flex w-full items-center gap-2.5 px-3 py-2 text-left text-muted-foreground hover:bg-muted hover:text-primary";
const accountMenuItemActiveClass =
  "flex w-full items-center gap-2.5 px-3 py-2 text-left bg-muted text-primary";
const accountMenuIconClass = "h-4 w-4 shrink-0";

export type RunAllMenuAction = {
  locationKey: string;
  label: string;
  disabled: boolean;
  onRun: () => void;
};

export type OwnerManagementOutlet = {
  ownerManagementAccess: "loading" | "ok" | "denied" | undefined;
  manageableOwnerAssignments: AdminOwner[] | null;
};

export function Layout() {
  const location = useLocation();
  const homePage = location.pathname === "/";
  const [runAll, setRunAll] = useState<RunAllMenuAction | null>(null);
  const { me, loading: authLoading } = useAuth();
  const signOutAndLeaveAdmin = useSignOut();
  const [sync, setSync] = useState<string | null>(null);
  const [collectionStatus, setCollectionStatus] = useState<CollectionStatus | "unavailable" | null>(
    null,
  );
  const rows = collectionStatus === "unavailable" ? [] : (collectionStatus?.repositories ?? null);
  const statusRequestId = useRef(0);
  const collectScope = useMemo(() => collectScopeFromPath(location.pathname), [location.pathname]);
  const [collecting, setCollecting] = useState(false);
  const [watchedScope, setWatchedScope] = useState<CollectScope | null>(null);
  const watching = collectScope != null && watchedScope === collectScope;
  const [error, setError] = useState<string | null>(null);
  const [access, setAccess] = useState<GitHubAccess | null>(null);
  const syncTime = formatSyncTime(sync);
  const [aboutOpen, setAboutOpen] = useState(false);
  const [githubAccessHref, setGithubAccessHref] = useState<string | null>(null);
  const [menuOwnerLogin, setMenuOwnerLogin] = useState<string | null>(me.ownerLogin);
  const [ownerAssignments, setOwnerAssignments] = useState<{
    userId: Me["userId"];
    owners: AdminOwner[];
  } | null>(null);
  const assignedOwners = ownerAssignments?.userId === me.userId ? ownerAssignments?.owners : null;
  const manageableOwnerAssignments = useMemo(
    () => (assignedOwners ? ownersWithGitHubAccess(assignedOwners) : null),
    [assignedOwners],
  );
  const manageableOwners = useMemo(
    () => manageableOwnerAssignments?.map(({ login }) => login) ?? null,
    [manageableOwnerAssignments],
  );
  const managementOwner = matchPath("/admin/owners/:owner/*", location.pathname)?.params.owner;
  const managementLogin = managementOwner && decodeURIComponent(managementOwner).trim();
  const ownerManagementAccess =
    managementLogin === undefined
      ? undefined
      : !managementLogin
        ? "denied"
        : manageableOwners == null
          ? "loading"
          : manageableOwners.some((login) => login.toLowerCase() === managementLogin.toLowerCase())
            ? "ok"
            : "denied";
  const ownerParam = managementOwner ?? matchPath("/:owner/*", location.pathname)?.params.owner;
  const analyticsOwner = ownerParam && decodeURIComponent(ownerParam).toLowerCase();
  // Collect's owner_admin gate is independent of whether the owner has tracked repositories.
  // Until this viewer's assignments load, don't flash controls or private notices.
  const collectionExpected =
    analyticsOwner && analyticsOwner !== "admin" && analyticsOwner !== "me"
      ? assignedOwners?.some(({ login }) => login.toLowerCase() === analyticsOwner) === true
      : undefined;
  const showScopeCollection = collectionExpected !== false;
  // The account-scoped response can be reused during navigation, but the target is always
  // recomputed from the current selection. The label, progress and commands share this filter.
  const scopedRows = useCallback(
    (statusRows: ProgressRow[]) => rowsForCollectTarget(statusRows, collectScope, manageableOwners),
    [collectScope, manageableOwners],
  );
  const progressRows = showScopeCollection ? scopedRows(rows ?? []) : [];
  const repositoryScope =
    collectScope?.kind === "repository" || collectScope?.kind === "repository-id";
  const repositoryId = repositoryScope ? (progressRows[0]?.id ?? null) : null;
  const progress = headerProgress({ repositoryId, rows: progressRows, watching });
  const scopedLive =
    watching || progressRows.some((row) => collectionInProgress(row.collectionStatus));
  const mutateBlocked = mutationBlockedReason(authLoading ? null : me);
  const allowMutations = canMutate(me) && !authLoading;
  // The management screen and its private footer share the same authorization result.
  const showOperationalStatus =
    !authLoading &&
    me.authenticated &&
    (ownerManagementAccess === undefined ? showScopeCollection : ownerManagementAccess === "ok");
  // Match main's account-level footer, using the server-authorized status response.
  // A narrower Collect target must not change this informational row.
  const footerLive =
    collecting || (rows ?? []).some((row) => collectionInProgress(row.collectionStatus));
  const briefState = showOperationalStatus
    ? collectionBriefState(footerLive, access?.planner)
    : null;
  const pollStatus = scopedLive || (showOperationalStatus && footerLive);

  const applyStatus = useCallback(
    (status: CollectionStatus | null | undefined, requestId: number) => {
      if (requestId !== statusRequestId.current) {
        return;
      }
      if (!status?.repositories) {
        setCollectionStatus("unavailable");
        return;
      }
      setSync(status.lastSyncAt);
      setCollectionStatus(status);
    },
    [],
  );

  const refreshStatus = useCallback(async () => {
    const requestId = ++statusRequestId.current;
    const status = await api<CollectionStatus>("/api/v1/collection-status");
    applyStatus(status, requestId);
    return status;
  }, [applyStatus]);

  useEffect(() => {
    function onTrackingChanged() {
      void refreshStatus().catch(() => undefined);
    }
    window.addEventListener(REPOSITORY_TRACKING_CHANGED, onTrackingChanged);
    return () => window.removeEventListener(REPOSITORY_TRACKING_CHANGED, onTrackingChanged);
  }, [refreshStatus]);

  useEffect(() => {
    let cancelled = false;
    // Promise.resolve keeps mocks that return a bare value (or undefined) on the async path,
    // matching the previous refreshStatus() await semantics.
    const requestId = ++statusRequestId.current;
    void Promise.resolve(api<CollectionStatus>("/api/v1/collection-status"))
      .then((status) => {
        if (cancelled) {
          return;
        }
        applyStatus(status, requestId);
      })
      .catch(() => {
        if (!cancelled && requestId === statusRequestId.current) {
          setSync(null);
          setCollectionStatus("unavailable");
        }
      });
    void Promise.resolve(loadGitHubAccess()).then((next) => {
      if (!cancelled) {
        setAccess(next);
      }
    });
    return () => {
      cancelled = true;
    };
  }, [location.pathname, applyStatus]);

  useEffect(() => {
    if (!pollStatus) {
      return;
    }
    const timer = window.setInterval(() => {
      refreshStatus()
        .then((status) => {
          const stillActive = scopedRows(status?.repositories ?? []).some((row) =>
            collectionInProgress(row.collectionStatus),
          );
          if (!stillActive) {
            setWatchedScope((current) => (current === collectScope ? null : current));
          }
        })
        .catch(() => undefined);
    }, 2500);
    return () => window.clearInterval(timer);
  }, [pollStatus, refreshStatus, collectScope, scopedRows]);

  async function collectNow() {
    if (!showCollect || collectDisabled) return;
    setCollecting(true);
    setWatchedScope(collectScope);
    setError(null);
    try {
      if (repositoryId != null) {
        await startCollection(repositoryId);
      } else {
        const status = await refreshStatus();
        const ids = scopedRows(status?.repositories ?? []).map((row) => row.id);
        const shownIds = new Set(progressRows.map((row) => row.id));
        if (rows != null && (ids.length !== shownIds.size || ids.some((id) => !shownIds.has(id)))) {
          setWatchedScope(null);
          setError("Repository selection changed. Open the account menu and try again.");
          return;
        }
        await Promise.all(ids.map((id) => startCollection(id)));
      }
      window.dispatchEvent(new Event("repos-collected"));
      const refreshed = await refreshStatus();
      const stillActive = scopedRows(refreshed?.repositories ?? []).some((row) =>
        collectionInProgress(row.collectionStatus),
      );
      if (!stillActive) {
        setWatchedScope(null);
      }
    } catch (err) {
      setWatchedScope(null);
      if (err instanceof ApiError && err.status === 401) {
        setError("Session expired. Sign in again.");
      } else {
        setError(err instanceof Error ? err.message : "Collect failed");
      }
    } finally {
      setCollecting(false);
    }
  }

  const label =
    collectScope?.kind === "repository" &&
    repositoryId == null &&
    collectionStatus != null &&
    collectionStatus !== "unavailable"
      ? "You can’t collect this repository."
      : collectButtonLabel(rows == null ? null : progressRows.length, repositoryId != null);
  const showCollect =
    allowMutations &&
    showScopeCollection &&
    collectScope != null &&
    (collectScope.kind !== "repository-id" || repositoryId != null);
  const collectDisabled =
    collecting ||
    collectionBlocked(access) ||
    (repositoryScope && repositoryId == null) ||
    (rows == null ? !homePage : progressRows.length === 0);
  const noToken = showOperationalStatus && access?.tokenState === "MISSING";
  const accessBanner = showOperationalStatus ? tokenBanner(access) : null;
  useEffect(() => {
    document.title = noToken ? "Repo Growth Monitor — no token" : "Repo Growth Monitor";
  }, [noToken]);

  useEffect(() => {
    // Guest chrome does not read these; avoid sync setState resets (react-hooks/set-state-in-effect).
    if (authLoading || !me.authenticated) {
      return;
    }
    let cancelled = false;
    void listAdminOwners()
      .then((owners) => {
        /* v8 ignore next */
        if (cancelled) return;
        setOwnerAssignments({ userId: me.userId, owners });
        const manageable = ownersWithGitHubAccess(owners);
        const href = githubAccessHrefForOwners(manageable);
        setGithubAccessHref(href ?? "/admin/github-access");
        const preferred =
          (me.ownerLogin &&
            manageable.find((row) => row.login.toLowerCase() === me.ownerLogin!.toLowerCase())
              ?.login) ||
          manageable[0]?.login ||
          me.ownerLogin ||
          null;
        setMenuOwnerLogin(preferred);
      })
      .catch(() => {
        /* v8 ignore next */
        if (cancelled) return;
        setOwnerAssignments({ userId: me.userId, owners: [] });
        setGithubAccessHref("/admin/github-access");
        setMenuOwnerLogin(me.ownerLogin);
      });
    return () => {
      cancelled = true;
    };
  }, [authLoading, me.authenticated, me.userId, me.ownerLogin]);

  return (
    <div className="flex min-h-screen flex-col bg-background">
      <header className="border-b bg-card">
        <div className="mx-auto flex max-w-6xl items-center justify-between gap-3 px-4 py-3.5 md:px-6">
          <div className="flex min-w-0 items-center gap-3">
            <NavLink
              to="/"
              className="flex min-w-0 items-center gap-2.5 text-slate-900"
              aria-label="Repo Growth Monitor"
            >
              <LogoMark className="h-8 w-8 shrink-0 object-contain" />
              <span className="truncate whitespace-nowrap text-[15px] leading-none tracking-tight">
                <span className="font-bold">Repo Growth</span>{" "}
                <span className="font-normal">Monitor</span>
              </span>
            </NavLink>
            {noToken && (
              <span className="hidden rounded-md bg-amber-100 px-2 py-1 text-xs font-medium text-amber-950 sm:inline">
                No GitHub token
              </span>
            )}
          </div>
          <AuthChrome
            me={me}
            loading={authLoading}
            onLogout={() => void signOutAndLeaveAdmin()}
            badgesHref={badgesMenuHref(location.pathname, menuOwnerLogin || me.ownerLogin)}
            repositoriesHref={repositoriesMenuHref(
              location.pathname,
              menuOwnerLogin || me.ownerLogin,
            )}
            githubAccessHref={githubAccessHref}
            runAll={allowMutations && runAll?.locationKey === location.key ? runAll : null}
            collect={
              showCollect
                ? {
                    label,
                    disabled: collectDisabled,
                    onCollect: () => void collectNow(),
                  }
                : null
            }
          />
        </div>
      </header>
      {showOperationalStatus && progress && (
        <div className="border-b bg-card">
          <p className="mx-auto max-w-6xl px-4 py-2 text-sm md:px-6">{progress}</p>
        </div>
      )}
      {accessBanner && (
        <div className="border-b bg-amber-50 text-amber-950">
          <p className="mx-auto max-w-6xl px-4 py-2 text-sm md:px-6">{accessBanner}</p>
        </div>
      )}
      <main className="mx-auto w-full max-w-6xl flex-1 px-4 pt-1 pb-6 md:px-6 md:pt-1 md:pb-8">
        <RouteScroll />
        <DashboardViewContext.Provider value={{ collectionExpected }}>
          <Outlet
            context={{
              allowMutations,
              mutateBlocked,
              setRunAll,
              ownerManagementAccess,
              manageableOwnerAssignments,
            }}
          />
        </DashboardViewContext.Provider>
      </main>
      <footer className="mt-auto border-t bg-card">
        <div className="mx-auto max-w-6xl space-y-2 px-4 py-4 text-xs text-muted-foreground md:px-6">
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
            {(showOperationalStatus || (!me.authenticated && !homePage)) && (
              <p>
                <span className="font-medium text-foreground">
                  {syncTime ? `Last sync: ${syncTime}` : "No successful sync yet"}
                </span>
                {briefState ? <span> · {briefState}</span> : null}
              </p>
            )}
            <button
              type="button"
              className="font-medium text-primary hover:underline"
              aria-expanded={aboutOpen}
              onClick={() => setAboutOpen((value) => !value)}
            >
              About data
            </button>
            {homePage && (
              <>
                <span aria-hidden="true">·</span>
                <a
                  className="font-medium text-primary hover:underline"
                  href={PROJECT_GITHUB}
                  target="_blank"
                  rel="noreferrer"
                >
                  GitHub
                </a>
              </>
            )}
          </div>
          {aboutOpen && (
            <div className="space-y-1">
              <p>
                Data is collected once per day. Referrers and paths show the latest GitHub snapshot;
                History has the change between snapshots.
              </p>
              {showOperationalStatus && access?.planner ? (
                <p>{headerSchedule(access.planner)}</p>
              ) : null}
            </div>
          )}
          {showOperationalStatus && error && <div className="text-sm text-red-600">{error}</div>}
        </div>
      </footer>
    </div>
  );
}

type CollectMenuAction = {
  label: string;
  disabled: boolean;
  onCollect: () => void;
};

function AuthChrome({
  me,
  loading,
  onLogout,
  collect,
  runAll,
  badgesHref,
  repositoriesHref,
  githubAccessHref,
}: {
  me: Me;
  loading: boolean;
  onLogout: () => void;
  collect: CollectMenuAction | null;
  runAll: RunAllMenuAction | null;
  badgesHref: string;
  repositoriesHref: string;
  githubAccessHref: string | null;
}) {
  const [open, setOpen] = useState(false);
  const rootRef = useRef<HTMLDivElement>(null);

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

  if (loading) {
    return <span className="text-muted-foreground">…</span>;
  }

  const authenticated = me.authenticated;
  const identity = me.displayName?.trim() || me.userId || "Account";
  const initial = identity.charAt(0).toUpperCase();
  const roleLabel = accountRoleLabel(me);
  const closeMenu = () => setOpen(false);

  if (!authenticated) {
    return <SignInWithGitHubLink href={me.loginUrl || "/login"} />;
  }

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
            {roleLabel && <div className="mt-0.5 text-xs text-muted-foreground">{roleLabel}</div>}
          </div>
          <NavLink
            to={repositoriesHref}
            role="menuitem"
            className={({ isActive }) =>
              isActive ? accountMenuItemActiveClass : accountMenuItemClass
            }
            onClick={closeMenu}
          >
            <Layers className={accountMenuIconClass} aria-hidden="true" />
            Repositories
          </NavLink>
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
          <NavLink
            to={badgesHref}
            role="menuitem"
            className={({ isActive }) =>
              isActive ? accountMenuItemActiveClass : accountMenuItemClass
            }
            onClick={closeMenu}
          >
            <Shield className={accountMenuIconClass} aria-hidden="true" />
            Badges
          </NavLink>
          {collect && (
            <button
              type="button"
              role="menuitem"
              className={`${accountMenuItemClass} disabled:cursor-not-allowed disabled:opacity-50`}
              disabled={collect.disabled}
              onClick={() => {
                closeMenu();
                collect.onCollect();
              }}
            >
              {collect.label}
            </button>
          )}
          {runAll && (
            <button
              type="button"
              role="menuitem"
              className={`${accountMenuItemClass} disabled:cursor-not-allowed disabled:opacity-50`}
              disabled={runAll.disabled}
              onClick={() => {
                closeMenu();
                runAll.onRun();
              }}
            >
              {runAll.label}
            </button>
          )}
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

function collectionBriefState(
  live: boolean,
  planner: GitHubAccess["planner"] | null | undefined,
): string | null {
  if (live) {
    return "Collecting…";
  }
  if (!planner) {
    return null;
  }
  return planner.open ? "Auto-collect window open" : "Outside auto-collect window";
}

/** Account-menu Badges: always the signed-in admin's owner; repo query when on a repo page. */
function badgesMenuHref(pathname: string, adminOwner: string | null): string {
  const owner = adminOwnerFrom(pathname, adminOwner);
  if (!owner) {
    return "/admin/badges";
  }
  const parts = pathname.split("/").filter(Boolean);
  if (parts.length >= 2 && parts[0] !== "admin") {
    const repository = decodeURIComponent(parts[1]);
    return `/admin/owners/${encodeURIComponent(owner)}/badges?repository=${encodeURIComponent(repository)}`;
  }
  return `/admin/owners/${encodeURIComponent(owner)}/badges`;
}

/** Account-menu Repositories: signed-in admin's owner management list. */
function repositoriesMenuHref(pathname: string, adminOwner: string | null): string {
  const owner = adminOwnerFrom(pathname, adminOwner);
  if (!owner) {
    return "/admin/repositories";
  }
  return `/admin/owners/${encodeURIComponent(owner)}/repositories`;
}

/** Subtitle under the account display name (mock: Administrator). */
function accountRoleLabel(me: Me): string | null {
  if (me.roles.includes("ADMIN")) {
    return "Administrator";
  }
  const identity = me.displayName?.trim() || me.userId || "Account";
  if (me.userId && me.userId !== identity) {
    return me.userId;
  }
  return null;
}

function adminOwnerFrom(pathname: string, adminOwner: string | null): string | null {
  if (adminOwner && adminOwner.trim()) {
    return adminOwner.trim();
  }
  const admin = pathname.match(/^\/admin\/owners\/([^/]+)\//);
  if (admin) {
    return decodeURIComponent(admin[1]);
  }
  const parts = pathname.split("/").filter(Boolean);
  if (parts.length >= 1 && parts[0] !== "admin") {
    return decodeURIComponent(parts[0]);
  }
  return null;
}

const REPOSITORY_ROUTES = [
  "/:owner/:repository",
  "/:owner/:repository/traffic/history",
  "/:owner/:repository/search-queries/:queryId",
  "/:owner/:repository/search-queries/:queryId/competitors/:githubRepositoryId",
  "/:owner/:repository/topics/:topic",
  "/:owner/:repository/topics/:topic/competitors/:githubRepositoryId",
];

function collectScopeFromPath(pathname: string): CollectScope | null {
  if (pathname === "/") return { kind: "home" };
  const managementOwner = matchPath("/admin/owners/:owner/repositories", pathname)?.params.owner;
  if (managementOwner) return { kind: "owner", login: decodeURIComponent(managementOwner) };
  const legacyRepo = pathname.match(/^\/admin\/repositories\/(\d+)(?:\/|$)/);
  if (legacyRepo) return { kind: "repository-id", id: Number(legacyRepo[1]) };
  const ownerParam = matchPath("/:owner/*", pathname)?.params.owner;
  if (!ownerParam) return null;
  const owner = decodeURIComponent(ownerParam);
  if (["admin", "me"].includes(owner.toLowerCase())) return null;
  for (const route of REPOSITORY_ROUTES) {
    const repository = matchPath(route, pathname)?.params.repository;
    if (repository) {
      return { kind: "repository", fullName: `${owner}/${decodeURIComponent(repository)}` };
    }
  }
  return matchPath("/:owner", pathname) ? { kind: "owner", login: owner } : null;
}

/** Idempotent collection command on the resource API. */
async function startCollection(repositoryId: number): Promise<void> {
  await api(`/api/v1/repositories/${repositoryId}/collections`, {
    method: "POST",
    headers: { "Idempotency-Key": crypto.randomUUID() },
  });
}
