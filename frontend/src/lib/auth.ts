import { api } from "./api";
import { readCookie } from "./cookies";

export type Me = {
  authenticated: boolean;
  userId: string | null;
  displayName: string | null;
  roles: string[];
  actions: string[];
  loginUrl: string;
  logoutUrl: string;
  /** GitHub owner login this admin manages; null when unknown or not admin. */
  ownerLogin: string | null;
  /** Personal cabinet has an active user-scoped PAT. */
  githubAccessConfigured: boolean;
  /** Membership rows with tracking enabled for this user. */
  trackedRepositoryCount: number;
};

export const anonymousMe: Me = {
  authenticated: false,
  userId: null,
  displayName: null,
  roles: [],
  actions: [],
  loginUrl: "/login",
  logoutUrl: "/logout",
  ownerLogin: null,
  githubAccessConfigured: false,
  trackedRepositoryCount: 0,
};

export function canMutate(me: Me | null | undefined): boolean {
  return Boolean(me?.authenticated && me.actions.includes("MUTATE"));
}

export function mutationBlockedReason(me: Me | null | undefined): string | null {
  if (me == null) {
    return "Checking access…";
  }
  if (!me.authenticated) {
    return "Sign in as an admin to change data.";
  }
  if (!canMutate(me)) {
    return "Admin role required to change data.";
  }
  return null;
}

export async function loadMe(): Promise<Me> {
  return api<Me>("/api/v1/me");
}

/** Logout may redirect to HTML; never parse the body as JSON. */
export async function signOut(logoutUrl: string): Promise<void> {
  const headers = new Headers();
  const csrf = readCookie("XSRF-TOKEN");
  if (csrf) {
    headers.set("X-XSRF-TOKEN", csrf);
  }
  await fetch(logoutUrl || "/logout", {
    method: "POST",
    headers,
    credentials: "include",
  });
}

/**
 * After Sign out: admin shells (`/admin`, `/admin/**`) go home so guests never land on
 * Sign-in-required / OwnerAdminGate walls. Public routes stay put (`null` = no navigate).
 */
export function postLogoutPath(pathname: string): string | null {
  const path = (pathname.split(/[?#]/, 1)[0] || "/").trim() || "/";
  if (path === "/admin" || path.startsWith("/admin/")) {
    return "/";
  }
  return null;
}
