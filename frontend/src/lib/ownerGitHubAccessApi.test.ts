import { beforeEach, describe, expect, it, vi } from "vitest";
import {
  addOwnerGitHubToken,
  deleteOwnerGitHubToken,
  getOwnerGitHubAccess,
  getOwnerGitHubCheck,
  githubAccessHrefForOwners,
  isCheckInProgress,
  listAdminOwners,
  loginUrlWithContinue,
  ownersWithGitHubAccess,
  replaceOwnerGitHubToken,
  startOwnerGitHubCheck,
  type AdminOwner,
} from "./ownerGitHubAccessApi";

const { api } = vi.hoisted(() => ({ api: vi.fn() }));

vi.mock("./api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("./api")>();
  return { ...actual, api };
});

const owners: AdminOwner[] = [
  { id: 1, login: "northstar", type: "USER", canManageGitHubAccess: true },
  { id: 2, login: "acme", type: "ORGANIZATION", canManageGitHubAccess: true },
  { id: 3, login: "other", type: "USER", canManageGitHubAccess: false },
];

beforeEach(() => {
  api.mockReset();
});

describe("ownerGitHubAccessApi helpers", () => {
  it("filters manageable owners and builds menu hrefs", () => {
    expect(ownersWithGitHubAccess(owners).map((row) => row.login)).toEqual(["northstar", "acme"]);
    expect(githubAccessHrefForOwners([])).toBeNull();
    expect(githubAccessHrefForOwners([owners[2]])).toBeNull();
    expect(githubAccessHrefForOwners([owners[0]])).toBe("/admin/github-access");
    expect(githubAccessHrefForOwners(owners)).toBe("/admin/github-access");
  });

  it("detects in-progress check states", () => {
    expect(isCheckInProgress("CHECKING")).toBe(true);
    expect(isCheckInProgress("pending")).toBe(true);
    expect(isCheckInProgress("QUEUED")).toBe(true);
    expect(isCheckInProgress("RUNNING")).toBe(true);
    expect(isCheckInProgress("SUCCEEDED")).toBe(false);
    expect(isCheckInProgress(null)).toBe(false);
    expect(isCheckInProgress(undefined)).toBe(false);
  });

  it("adds a safe continue query only for /login + /admin paths", () => {
    expect(loginUrlWithContinue("/login", "/admin/github-access")).toBe(
      "/login?continue=%2Fadmin%2Fgithub-access",
    );
    expect(loginUrlWithContinue("/oauth2/authorization/oidc", "/admin/github-access")).toBe(
      "/oauth2/authorization/oidc",
    );
    expect(loginUrlWithContinue("/login", "https://evil.example/")).toBe("/login");
    expect(loginUrlWithContinue("/login", "/elsewhere")).toBe("/login");
    expect(loginUrlWithContinue("/login", "/admin/repositories")).toBe(
      "/login?continue=%2Fadmin%2Frepositories",
    );
    expect(loginUrlWithContinue("/login", "admin/github-access")).toBe(
      "/login?continue=%2Fadmin%2Fgithub-access",
    );
    expect(loginUrlWithContinue("http://localhost/login", "/admin/owners/a/github-access")).toContain(
      "continue=",
    );
    // Relative URL with an unparseable base should fall through safely.
    expect(loginUrlWithContinue("::", "/admin/github-access")).toBe("::");
  });

  it("listAdminOwners accepts array or items envelope", async () => {
    api.mockResolvedValueOnce([{ id: 1, login: "a", type: "USER", canManageGitHubAccess: true }]);
    expect(await listAdminOwners()).toHaveLength(1);
    api.mockResolvedValueOnce({
      items: [{ id: 2, login: "b", type: "USER", canManageGitHubAccess: true }],
    });
    expect(await listAdminOwners()).toEqual([
      { id: 2, login: "b", type: "USER", canManageGitHubAccess: true },
    ]);
    api.mockResolvedValueOnce({});
    expect(await listAdminOwners()).toEqual([]);
  });

  it("calls owner-scoped connection endpoints with CSRF-ready api()", async () => {
    const connection = {
      owner: { id: 1, login: "northstar" },
      configured: true,
      credential: {
        name: "primary",
        description: null,
        version: 2,
        expiresAt: null,
        lastCheck: null,
      },
    };
    api.mockResolvedValueOnce(connection);
    expect(await getOwnerGitHubAccess("northstar")).toEqual(connection);
    expect(api).toHaveBeenCalledWith("/api/v1/admin/owners/northstar/github-access", {
      signal: undefined,
    });

    api.mockResolvedValueOnce(connection);
    await addOwnerGitHubToken("northstar", {
      token: "ghp_x",
      expiresAt: "  ",
    });
    expect(api).toHaveBeenLastCalledWith("/api/v1/admin/owners/northstar/github-access/token", {
      method: "POST",
      body: JSON.stringify({
        token: "ghp_x",
        expiresAt: null,
      }),
    });

    api.mockResolvedValueOnce(connection);
    await replaceOwnerGitHubToken("northstar", {
      token: "ghp_y",
      expiresAt: "2030-01-01",
      expectedVersion: 2,
    });
    expect(api).toHaveBeenLastCalledWith("/api/v1/admin/owners/northstar/github-access/token", {
      method: "PUT",
      body: JSON.stringify({
        token: "ghp_y",
        expiresAt: "2030-01-01",
        expectedVersion: 2,
      }),
    });

    api.mockResolvedValueOnce(undefined);
    await deleteOwnerGitHubToken("acme org");
    expect(api).toHaveBeenLastCalledWith(
      "/api/v1/admin/owners/acme%20org/github-access/token",
      { method: "DELETE" },
    );

    api.mockResolvedValueOnce({ checkId: "c1", state: "CHECKING" });
    expect(await startOwnerGitHubCheck("northstar")).toEqual({
      checkId: "c1",
      state: "CHECKING",
    });
    expect(api).toHaveBeenLastCalledWith("/api/v1/admin/owners/northstar/github-access/checks", {
      method: "POST",
    });

    api.mockResolvedValueOnce({
      id: "c1",
      credentialVersion: 2,
      state: "SUCCEEDED",
      checkedAt: null,
      resultCode: "OK",
      summary: "ok",
    });
    await getOwnerGitHubCheck("northstar", "c1");
    expect(api).toHaveBeenLastCalledWith(
      "/api/v1/admin/owners/northstar/github-access/checks/c1",
      { signal: undefined },
    );
  });
});
