import { api } from "./api";

/** Owner the current user may administer for GitHub access. */
export type AdminOwner = {
  id: number;
  login: string;
  type: string;
  canManageGitHubAccess: boolean;
};

export type OwnerGitHubCheckState =
  | "NOT_CHECKED"
  | "CHECKING"
  | "SUCCEEDED"
  | "FAILED"
  | "TOKEN_REJECTED"
  | "PARTIAL_ACCESS"
  | "RATE_LIMITED"
  | "UNAVAILABLE"
  | (string & {});

export type OwnerGitHubCheck = {
  id: string;
  credentialVersion: number;
  state: OwnerGitHubCheckState;
  checkedAt: string | null;
  resultCode: string | null;
  summary: string | null;
};

export type OwnerGitHubCredential = {
  name: string;
  description: string | null;
  version: number;
  expiresAt: string | null;
  lastCheck: OwnerGitHubCheck | null;
};

export type OwnerGitHubAccessConnection = {
  owner: { id: number; login: string };
  configured: boolean;
  credential: OwnerGitHubCredential | null;
};

export type AddOwnerGitHubTokenRequest = {
  name: string;
  description?: string | null;
  token: string;
  expiresAt?: string | null;
};

export type ReplaceOwnerGitHubTokenRequest = {
  token: string;
  expiresAt?: string | null;
  expectedVersion: number;
};

export type StartOwnerGitHubCheckResponse = {
  checkId: string;
  state: OwnerGitHubCheckState;
};

const ADMIN_OWNERS_PATH = "/api/v1/me/admin-owners";

function ownerAccessBase(ownerLogin: string): string {
  return `/api/v1/admin/owners/${encodeURIComponent(ownerLogin)}/github-access`;
}

export async function listAdminOwners(signal?: AbortSignal): Promise<AdminOwner[]> {
  const body = await api<AdminOwner[] | { items?: AdminOwner[] }>(ADMIN_OWNERS_PATH, { signal });
  if (Array.isArray(body)) {
    return body;
  }
  return Array.isArray(body?.items) ? body.items : [];
}

export function ownersWithGitHubAccess(owners: AdminOwner[]): AdminOwner[] {
  return owners.filter((owner) => owner.canManageGitHubAccess);
}

/** Account-menu / entry href from admin-owners list. */
export function githubAccessHrefForOwners(owners: AdminOwner[]): string | null {
  const manageable = ownersWithGitHubAccess(owners);
  if (manageable.length === 0) {
    return null;
  }
  if (manageable.length === 1) {
    return `/admin/owners/${encodeURIComponent(manageable[0].login)}/github-access`;
  }
  return "/admin/github-access";
}

export async function getOwnerGitHubAccess(
  ownerLogin: string,
  signal?: AbortSignal,
): Promise<OwnerGitHubAccessConnection> {
  return api<OwnerGitHubAccessConnection>(ownerAccessBase(ownerLogin), { signal });
}

export async function addOwnerGitHubToken(
  ownerLogin: string,
  body: AddOwnerGitHubTokenRequest,
): Promise<OwnerGitHubAccessConnection> {
  return api<OwnerGitHubAccessConnection>(`${ownerAccessBase(ownerLogin)}/token`, {
    method: "POST",
    body: JSON.stringify({
      name: body.name,
      description: body.description?.trim() ? body.description.trim() : null,
      token: body.token,
      expiresAt: body.expiresAt?.trim() ? body.expiresAt.trim() : null,
    }),
  });
}

export async function replaceOwnerGitHubToken(
  ownerLogin: string,
  body: ReplaceOwnerGitHubTokenRequest,
): Promise<OwnerGitHubAccessConnection> {
  return api<OwnerGitHubAccessConnection>(`${ownerAccessBase(ownerLogin)}/token`, {
    method: "PUT",
    body: JSON.stringify({
      token: body.token,
      expiresAt: body.expiresAt?.trim() ? body.expiresAt.trim() : null,
      expectedVersion: body.expectedVersion,
    }),
  });
}

export async function deleteOwnerGitHubToken(ownerLogin: string): Promise<void> {
  await api<void>(`${ownerAccessBase(ownerLogin)}/token`, { method: "DELETE" });
}

export async function startOwnerGitHubCheck(
  ownerLogin: string,
): Promise<StartOwnerGitHubCheckResponse> {
  return api<StartOwnerGitHubCheckResponse>(`${ownerAccessBase(ownerLogin)}/checks`, {
    method: "POST",
  });
}

export async function getOwnerGitHubCheck(
  ownerLogin: string,
  checkId: string,
  signal?: AbortSignal,
): Promise<OwnerGitHubCheck> {
  return api<OwnerGitHubCheck>(
    `${ownerAccessBase(ownerLogin)}/checks/${encodeURIComponent(checkId)}`,
    { signal },
  );
}

export function isCheckInProgress(state: OwnerGitHubCheckState | null | undefined): boolean {
  if (!state) {
    return false;
  }
  const upper = state.toUpperCase();
  return upper === "CHECKING" || upper === "PENDING" || upper === "QUEUED" || upper === "RUNNING";
}

/** Safe continue target for mock `/login?continue=` when the backend supports it. */
export function loginUrlWithContinue(loginUrl: string, continuePath: string): string {
  const path = continuePath.startsWith("/") ? continuePath : `/${continuePath}`;
  if (!path.startsWith("/admin/") || path.includes("//") || path.includes("://")) {
    return loginUrl;
  }
  try {
    const base = loginUrl.startsWith("http") ? loginUrl : `http://local.invalid${loginUrl}`;
    const url = new URL(base);
    if (url.pathname !== "/login" && !url.pathname.endsWith("/login")) {
      return loginUrl;
    }
    url.searchParams.set("continue", path);
    if (loginUrl.startsWith("http")) {
      return url.toString();
    }
    return `${url.pathname}${url.search}${url.hash}`;
  } catch {
    return loginUrl;
  }
}
