import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";
import { anonymousMe } from "./lib/auth";

const { loadMe, api, listAdminOwners, getOwnerGitHubAccess } = vi.hoisted(() => ({
  loadMe: vi.fn(),
  api: vi.fn(),
  listAdminOwners: vi.fn(),
  getOwnerGitHubAccess: vi.fn(),
}));

vi.mock("./lib/auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("./lib/auth")>();
  return { ...actual, loadMe, signOut: vi.fn() };
});

vi.mock("./lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("./lib/api")>();
  return { ...actual, api };
});

vi.mock("./lib/ownerGitHubAccessApi", async (importOriginal) => {
  const actual = await importOriginal<typeof import("./lib/ownerGitHubAccessApi")>();
  return { ...actual, listAdminOwners, getOwnerGitHubAccess };
});

const adminMe = {
  ...anonymousMe,
  authenticated: true,
  userId: "1",
  displayName: "Admin",
  roles: ["USER", "ADMIN"],
  actions: ["MUTATE"],
  ownerLogin: "northstar",
};

const ownerAdminMe = {
  ...anonymousMe,
  authenticated: true,
  userId: "2",
  displayName: "Owner Admin",
  roles: ["USER"],
  actions: [],
  ownerLogin: null,
};

afterEach(() => cleanup());

describe("App GitHub access routes", () => {
  it("requires sign-in for guests on the owner github-access page", async () => {
    loadMe.mockResolvedValue(anonymousMe);
    api.mockResolvedValue({});
    listAdminOwners.mockResolvedValue([]);
    render(
      <MemoryRouter initialEntries={["/admin/owners/northstar/github-access"]}>
        <App />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("heading", { name: "Sign in required" })).toBeInTheDocument();
    const continueLink = screen
      .getAllByRole("link", { name: "Sign in" })
      .find((el) => el.getAttribute("href")?.includes("continue="));
    expect(continueLink).toHaveAttribute(
      "href",
      "/login?continue=%2Fadmin%2Fowners%2Fnorthstar%2Fgithub-access",
    );
  });

  it("denies users who cannot manage the owner", async () => {
    loadMe.mockResolvedValue(ownerAdminMe);
    api.mockResolvedValue({});
    listAdminOwners.mockResolvedValue([
      { id: 1, login: "other", type: "USER", canManageGitHubAccess: true },
    ]);
    render(
      <MemoryRouter initialEntries={["/admin/owners/northstar/github-access"]}>
        <App />
      </MemoryRouter>,
    );
    expect(
      await screen.findByRole("heading", { name: "GitHub access unavailable" }),
    ).toBeInTheDocument();
  });

  it("allows owner-admins without global ADMIN through OwnerAdminGate", async () => {
    loadMe.mockResolvedValue(ownerAdminMe);
    api.mockResolvedValue({});
    listAdminOwners.mockResolvedValue([
      { id: 1, login: "northstar", type: "USER", canManageGitHubAccess: true },
    ]);
    getOwnerGitHubAccess.mockResolvedValue({
      owner: { id: 1, login: "northstar" },
      configured: false,
      credential: null,
    });
    render(
      <MemoryRouter initialEntries={["/admin/owners/northstar/github-access"]}>
        <App />
      </MemoryRouter>,
    );
    await waitFor(() =>
      expect(screen.getByRole("heading", { name: "Add your GitHub token" })).toBeInTheDocument(),
    );
  });

  it("denies global ADMIN when admin-owners cannot confirm owner assignment", async () => {
    loadMe.mockResolvedValue(adminMe);
    api.mockResolvedValue({ repositories: [], lastSyncAt: null });
    listAdminOwners.mockRejectedValue(new Error("unavailable"));
    render(
      <MemoryRouter initialEntries={["/admin/owners/northstar/github-access"]}>
        <App />
      </MemoryRouter>,
    );
    expect(
      await screen.findByRole("heading", { name: "GitHub access unavailable" }),
    ).toBeInTheDocument();
  });

  it("auto-opens an owner page from the entry route", async () => {
    loadMe.mockResolvedValue(adminMe);
    api.mockResolvedValue({ repositories: [], lastSyncAt: null });
    listAdminOwners.mockResolvedValue([
      { id: 1, login: "northstar", type: "USER", canManageGitHubAccess: true },
      { id: 2, login: "acme", type: "ORGANIZATION", canManageGitHubAccess: true },
    ]);
    getOwnerGitHubAccess.mockResolvedValue({
      owner: { id: 1, login: "northstar" },
      configured: false,
      credential: null,
    });
    render(
      <MemoryRouter initialEntries={["/admin/github-access"]}>
        <App />
      </MemoryRouter>,
    );
    expect(
      await screen.findByRole("heading", { name: "Add your GitHub token" }),
    ).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Switch owner/i })).not.toBeInTheDocument();
  });

  it("shows in-page token CTA and admin-owner redirect gates", async () => {
    loadMe.mockResolvedValue(ownerAdminMe);
    api.mockResolvedValue({ repositories: [], lastSyncAt: null });
    listAdminOwners.mockResolvedValue([]);
    render(
      <MemoryRouter initialEntries={["/admin/owners/northstar/repositories"]}>
        <App />
      </MemoryRouter>,
    );
    expect(
      await screen.findByRole("heading", { name: "Connect a GitHub token" }),
    ).toBeInTheDocument();
    cleanup();

    loadMe.mockResolvedValue(adminMe);
    listAdminOwners.mockResolvedValue([
      { id: 1, login: "northstar", type: "USER", canManageGitHubAccess: true },
    ]);
    api.mockImplementation((path: string) => {
      if (String(path).includes("/system/status")) {
        return Promise.resolve({ tokenState: "OK", rateLimitReset: null });
      }
      if (String(path).includes("/admin/repositories")) {
        return Promise.resolve([]);
      }
      return Promise.resolve({ repositories: [], lastSyncAt: null });
    });
    render(
      <MemoryRouter initialEntries={["/admin/repositories"]}>
        <App />
      </MemoryRouter>,
    );
    expect(
      await screen.findByRole("heading", { name: "northstar repositories" }),
    ).toBeInTheDocument();
    cleanup();

    loadMe.mockResolvedValue({ ...adminMe, ownerLogin: null });
    listAdminOwners.mockResolvedValue([]);
    getOwnerGitHubAccess.mockResolvedValue({
      owner: { id: 1, login: "northstar" },
      configured: false,
      credential: null,
    });
    render(
      <MemoryRouter initialEntries={["/admin/repositories"]}>
        <App />
      </MemoryRouter>,
    );
    expect(
      await screen.findByText(/You do not have admin access to any GitHub owners yet/),
    ).toBeInTheDocument();
    cleanup();

    loadMe.mockResolvedValue(anonymousMe);
    render(
      <MemoryRouter initialEntries={["/admin/badges"]}>
        <App />
      </MemoryRouter>,
    );
    expect(
      await screen.findByRole("heading", { name: "Sign in required" }),
    ).toBeInTheDocument();
  });
});
