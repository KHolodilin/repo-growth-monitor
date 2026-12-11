import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AuthProvider } from "../lib/AuthContext";
import { anonymousMe } from "../lib/auth";
import type { UserGitHubAccessConnection } from "../lib/userGitHubAccessApi";
import UserGitHubAccessPage from "./UserGitHubAccessPage";

const {
  loadMe,
  getUserGitHubAccess,
  addUserGitHubToken,
  replaceUserGitHubToken,
  deleteUserGitHubToken,
  startUserGitHubCheck,
  getUserGitHubCheck,
} = vi.hoisted(() => ({
  loadMe: vi.fn(),
  getUserGitHubAccess: vi.fn(),
  addUserGitHubToken: vi.fn(),
  replaceUserGitHubToken: vi.fn(),
  deleteUserGitHubToken: vi.fn(),
  startUserGitHubCheck: vi.fn(),
  getUserGitHubCheck: vi.fn(),
}));

vi.mock("../lib/auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/auth")>();
  return { ...actual, loadMe };
});

vi.mock("../lib/userGitHubAccessApi", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/userGitHubAccessApi")>();
  return {
    ...actual,
    getUserGitHubAccess,
    addUserGitHubToken,
    replaceUserGitHubToken,
    deleteUserGitHubToken,
    startUserGitHubCheck,
    getUserGitHubCheck,
  };
});

const userMe = {
  ...anonymousMe,
  authenticated: true,
  userId: "9",
  displayName: "Newcomer",
  roles: ["USER"],
  githubAccessConfigured: false,
  trackedRepositoryCount: 0,
};

const emptyConnection: UserGitHubAccessConnection = {
  configured: false,
  credential: null,
};

const savedConnection: UserGitHubAccessConnection = {
  configured: true,
  credential: {
    name: "Newcomer · personal",
    description: null,
    version: 1,
    expiresAt: null,
    lastCheck: null,
  },
};

afterEach(() => cleanup());

beforeEach(() => {
  loadMe.mockReset();
  getUserGitHubAccess.mockReset();
  addUserGitHubToken.mockReset();
  replaceUserGitHubToken.mockReset();
  deleteUserGitHubToken.mockReset();
  startUserGitHubCheck.mockReset();
  getUserGitHubCheck.mockReset();
});

describe("UserGitHubAccessPage", () => {
  it("asks guests to sign in", async () => {
    loadMe.mockResolvedValue(anonymousMe);
    render(
      <MemoryRouter>
        <AuthProvider>
          <UserGitHubAccessPage />
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("heading", { name: "Sign in required" })).toBeInTheDocument();
  });

  it("surfaces load and save errors", async () => {
    loadMe.mockResolvedValue(userMe);
    getUserGitHubAccess.mockRejectedValue(new Error("load boom"));
    addUserGitHubToken.mockRejectedValue(new Error("save boom"));

    render(
      <MemoryRouter>
        <AuthProvider>
          <UserGitHubAccessPage />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(await screen.findByRole("alert")).toHaveTextContent("load boom");
    getUserGitHubAccess.mockResolvedValue(emptyConnection);
    await userEvent.type(screen.getByLabelText("Personal access token"), "ghp_x");
    await userEvent.type(screen.getByLabelText(/Expires at/), "2027-01-01T00:00:00Z");
    await userEvent.click(screen.getByRole("button", { name: "Save token" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("save boom");
  });

  it("saves a first personal token", async () => {
    loadMe.mockResolvedValue(userMe);
    getUserGitHubAccess.mockResolvedValue(emptyConnection);
    addUserGitHubToken.mockResolvedValue(savedConnection);
    loadMe.mockResolvedValueOnce(userMe).mockResolvedValue({
      ...userMe,
      githubAccessConfigured: true,
    });

    render(
      <MemoryRouter>
        <AuthProvider>
          <UserGitHubAccessPage />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(await screen.findByText("No personal token configured.")).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText("Personal access token"), "ghp_test_token");
    await userEvent.click(screen.getByRole("button", { name: "Save token" }));

    await waitFor(() =>
      expect(addUserGitHubToken).toHaveBeenCalledWith({
        token: "ghp_test_token",
        expiresAt: null,
      }),
    );
    expect(await screen.findByText(/Newcomer · personal/)).toBeInTheDocument();
  });

  it("replaces, checks, and removes an existing token", async () => {
    loadMe.mockResolvedValue({ ...userMe, githubAccessConfigured: true });
    getUserGitHubAccess.mockResolvedValue(savedConnection);
    replaceUserGitHubToken.mockResolvedValue({
      ...savedConnection,
      credential: { ...savedConnection.credential!, version: 2 },
    });
    startUserGitHubCheck.mockResolvedValue({
      checkId: "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
      credentialVersion: 2,
      state: "PENDING",
      checkedAt: null,
      resultCode: null,
      summary: null,
      coalesced: false,
    });
    deleteUserGitHubToken.mockResolvedValue(undefined);
    getUserGitHubAccess
      .mockResolvedValueOnce(savedConnection)
      .mockResolvedValueOnce({
        ...savedConnection,
        credential: {
          ...savedConnection.credential!,
          version: 2,
          lastCheck: {
            id: "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
            credentialVersion: 2,
            state: "PENDING",
            checkedAt: null,
            resultCode: null,
            summary: null,
          },
        },
      })
      .mockResolvedValueOnce(emptyConnection);

    render(
      <MemoryRouter>
        <AuthProvider>
          <UserGitHubAccessPage />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(await screen.findByText(/version 1/)).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText("Personal access token"), "ghp_replace");
    await userEvent.click(screen.getByRole("button", { name: "Replace token" }));
    await waitFor(() =>
      expect(replaceUserGitHubToken).toHaveBeenCalledWith({
        token: "ghp_replace",
        expiresAt: null,
        expectedVersion: 1,
      }),
    );

    await userEvent.click(screen.getByRole("button", { name: "Check access" }));
    await waitFor(() => expect(startUserGitHubCheck).toHaveBeenCalled());

    await userEvent.click(screen.getByRole("button", { name: "Remove token" }));
    await waitFor(() => expect(deleteUserGitHubToken).toHaveBeenCalled());
    expect(await screen.findByText("No personal token configured.")).toBeInTheDocument();
  });

  it("polls in-progress checks and surfaces check/delete failures", async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    loadMe.mockResolvedValue({ ...userMe, githubAccessConfigured: true });
    getUserGitHubAccess.mockResolvedValue({
      configured: true,
      credential: {
        name: "Newcomer · personal",
        description: null,
        version: 1,
        expiresAt: null,
        lastCheck: {
          id: "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
          credentialVersion: 1,
          state: "CHECKING",
          checkedAt: null,
          resultCode: null,
          summary: null,
        },
      },
    });
    getUserGitHubCheck.mockRejectedValueOnce("transient").mockResolvedValue({
      checkId: "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
      credentialVersion: 1,
      state: "SUCCESS",
      checkedAt: "2026-12-03T12:00:00Z",
      resultCode: "OK",
      summary: "scopes look good",
      coalesced: false,
    });
    startUserGitHubCheck
      .mockRejectedValueOnce(new Error("check boom"))
      .mockRejectedValueOnce("check boom");
    deleteUserGitHubToken
      .mockRejectedValueOnce(new Error("delete boom"))
      .mockRejectedValueOnce("delete boom");

    render(
      <MemoryRouter>
        <AuthProvider>
          <UserGitHubAccessPage />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(await screen.findByText(/Last check: CHECKING/)).toBeInTheDocument();
    await vi.advanceTimersByTimeAsync(2100);
    await vi.advanceTimersByTimeAsync(2100);
    expect(await screen.findByText(/scopes look good/)).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Check access" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("check boom");
    await userEvent.click(screen.getByRole("button", { name: "Check access" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Check failed");
    await userEvent.click(screen.getByRole("button", { name: "Remove token" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("delete boom");
    await userEvent.click(screen.getByRole("button", { name: "Remove token" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Delete failed");
    vi.useRealTimers();
  });

  it("falls back when load rejects with a non-Error and loginUrl is empty", async () => {
    loadMe.mockResolvedValue({ ...anonymousMe, loginUrl: "" });
    render(
      <MemoryRouter>
        <AuthProvider>
          <UserGitHubAccessPage />
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("link", { name: "Sign in" })).toHaveAttribute("href", "/login");
    cleanup();

    loadMe.mockResolvedValue(userMe);
    getUserGitHubAccess.mockRejectedValue("load boom");
    addUserGitHubToken.mockRejectedValue("save boom");
    render(
      <MemoryRouter>
        <AuthProvider>
          <UserGitHubAccessPage />
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("alert")).toHaveTextContent("Failed to load GitHub access");
    await userEvent.type(screen.getByLabelText("Personal access token"), "ghp_x");
    await userEvent.click(screen.getByRole("button", { name: "Save token" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Could not save token");
  });
});
