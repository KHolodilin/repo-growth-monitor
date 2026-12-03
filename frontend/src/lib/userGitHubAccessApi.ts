import { api } from "./api";

export type UserGitHubCheck = {
  id: string;
  credentialVersion: number;
  state: string;
  checkedAt: string | null;
  resultCode: string | null;
  summary: string | null;
};

export type UserGitHubCredential = {
  name: string;
  description: string | null;
  version: number;
  expiresAt: string | null;
  lastCheck: UserGitHubCheck | null;
};

export type UserGitHubAccessConnection = {
  configured: boolean;
  credential: UserGitHubCredential | null;
};

export type UserMembershipRepository = {
  id: number;
  githubId: number;
  fullName: string;
  visibility: string;
  trackingEnabled: boolean;
  accountAccessible: boolean;
};

const ACCESS_BASE = "/api/v1/me/github-access";
const REPOS_BASE = "/api/v1/me/repositories";

export async function getUserGitHubAccess(
  signal?: AbortSignal,
): Promise<UserGitHubAccessConnection> {
  return api<UserGitHubAccessConnection>(ACCESS_BASE, { signal });
}

export async function addUserGitHubToken(body: {
  token: string;
  expiresAt?: string | null;
}): Promise<UserGitHubAccessConnection> {
  return api<UserGitHubAccessConnection>(`${ACCESS_BASE}/token`, {
    method: "POST",
    body: JSON.stringify({
      token: body.token,
      expiresAt: body.expiresAt?.trim() ? body.expiresAt.trim() : null,
    }),
  });
}

export async function replaceUserGitHubToken(body: {
  token: string;
  expiresAt?: string | null;
  expectedVersion: number;
}): Promise<UserGitHubAccessConnection> {
  return api<UserGitHubAccessConnection>(`${ACCESS_BASE}/token`, {
    method: "PUT",
    body: JSON.stringify({
      token: body.token,
      expiresAt: body.expiresAt?.trim() ? body.expiresAt.trim() : null,
      expectedVersion: body.expectedVersion,
    }),
  });
}

export async function deleteUserGitHubToken(): Promise<void> {
  await api<void>(`${ACCESS_BASE}/token`, { method: "DELETE" });
}

export async function startUserGitHubCheck(): Promise<{ checkId: string; state: string }> {
  return api<{ checkId: string; state: string }>(`${ACCESS_BASE}/checks`, { method: "POST" });
}

export async function getUserGitHubCheck(
  checkId: string,
  signal?: AbortSignal,
): Promise<{
  checkId: string;
  credentialVersion: number;
  state: string;
  checkedAt: string | null;
  resultCode: string | null;
  summary: string | null;
  coalesced: boolean;
}> {
  return api(`${ACCESS_BASE}/checks/${encodeURIComponent(checkId)}`, { signal });
}

export async function listUserRepositories(
  signal?: AbortSignal,
): Promise<UserMembershipRepository[]> {
  return api<UserMembershipRepository[]>(REPOS_BASE, { signal });
}

export async function refreshUserRepositories(): Promise<{
  coalesced: boolean;
  credentialRef: string;
}> {
  return api(`${REPOS_BASE}/refresh`, { method: "POST" });
}

export async function setUserRepositoryTracking(
  id: number,
  enabled: boolean,
): Promise<UserMembershipRepository> {
  return api<UserMembershipRepository>(`${REPOS_BASE}/${id}/tracking`, {
    method: "PUT",
    body: JSON.stringify({ enabled }),
  });
}

export function isUserCheckInProgress(state: string | null | undefined): boolean {
  return state === "PENDING" || state === "CHECKING";
}
