import { afterEach, describe, expect, it, vi } from "vitest";
import {
  addUserGitHubToken,
  deleteUserGitHubToken,
  getUserGitHubAccess,
  getUserGitHubCheck,
  isUserCheckInProgress,
  listUserRepositories,
  refreshUserRepositories,
  replaceUserGitHubToken,
  setUserRepositoryTracking,
  startUserGitHubCheck,
} from "./userGitHubAccessApi";

const { api } = vi.hoisted(() => ({ api: vi.fn() }));

vi.mock("./api", () => ({ api }));

afterEach(() => {
  api.mockReset();
});

describe("userGitHubAccessApi", () => {
  it("loads connection and repositories", async () => {
    api.mockResolvedValueOnce({ configured: false, credential: null });
    await expect(getUserGitHubAccess()).resolves.toEqual({
      configured: false,
      credential: null,
    });
    expect(api).toHaveBeenCalledWith("/api/v1/me/github-access", { signal: undefined });

    api.mockResolvedValueOnce([]);
    await expect(listUserRepositories()).resolves.toEqual([]);
    expect(api).toHaveBeenCalledWith("/api/v1/me/repositories", { signal: undefined });
  });

  it("mutates token and tracking", async () => {
    api.mockResolvedValue({ configured: true, credential: { version: 1 } });
    await addUserGitHubToken({ token: "ghp_x", expiresAt: " " });
    expect(api).toHaveBeenCalledWith("/api/v1/me/github-access/token", {
      method: "POST",
      body: JSON.stringify({ token: "ghp_x", expiresAt: null }),
    });

    await replaceUserGitHubToken({
      token: "ghp_y",
      expectedVersion: 1,
      expiresAt: "2027-01-01T00:00:00Z",
    });
    expect(api).toHaveBeenCalledWith("/api/v1/me/github-access/token", {
      method: "PUT",
      body: JSON.stringify({
        token: "ghp_y",
        expiresAt: "2027-01-01T00:00:00Z",
        expectedVersion: 1,
      }),
    });

    api.mockResolvedValue(undefined);
    await deleteUserGitHubToken();
    expect(api).toHaveBeenCalledWith("/api/v1/me/github-access/token", { method: "DELETE" });

    api.mockResolvedValue({ id: 1, trackingEnabled: true });
    await setUserRepositoryTracking(1, true);
    expect(api).toHaveBeenCalledWith("/api/v1/me/repositories/1/tracking", {
      method: "PUT",
      body: JSON.stringify({ enabled: true }),
    });
  });

  it("starts checks and refresh", async () => {
    api.mockResolvedValue({ checkId: "c1", state: "PENDING" });
    await startUserGitHubCheck();
    expect(api).toHaveBeenCalledWith("/api/v1/me/github-access/checks", { method: "POST" });

    api.mockResolvedValue({ checkId: "c1", state: "SUCCESS" });
    await getUserGitHubCheck("c1");
    expect(api).toHaveBeenCalledWith("/api/v1/me/github-access/checks/c1", { signal: undefined });

    api.mockResolvedValue({ coalesced: false, credentialRef: "user-1" });
    await refreshUserRepositories();
    expect(api).toHaveBeenCalledWith("/api/v1/me/repositories/refresh", { method: "POST" });
  });

  it("detects in-progress checks", () => {
    expect(isUserCheckInProgress("PENDING")).toBe(true);
    expect(isUserCheckInProgress("CHECKING")).toBe(true);
    expect(isUserCheckInProgress("SUCCESS")).toBe(false);
    expect(isUserCheckInProgress(null)).toBe(false);
    expect(isUserCheckInProgress(undefined)).toBe(false);
  });

  it("omits blank expiresAt on add and replace", async () => {
    api.mockResolvedValue({ configured: true, credential: null });
    await addUserGitHubToken({ token: "ghp_z" });
    expect(api).toHaveBeenCalledWith("/api/v1/me/github-access/token", {
      method: "POST",
      body: JSON.stringify({ token: "ghp_z", expiresAt: null }),
    });
    await addUserGitHubToken({ token: "ghp_z", expiresAt: "  2027-06-01T00:00:00Z  " });
    expect(api).toHaveBeenCalledWith("/api/v1/me/github-access/token", {
      method: "POST",
      body: JSON.stringify({ token: "ghp_z", expiresAt: "2027-06-01T00:00:00Z" }),
    });
    await replaceUserGitHubToken({ token: "ghp_z", expectedVersion: 2, expiresAt: null });
    expect(api).toHaveBeenCalledWith("/api/v1/me/github-access/token", {
      method: "PUT",
      body: JSON.stringify({ token: "ghp_z", expiresAt: null, expectedVersion: 2 }),
    });
  });
});
