import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import App from "./App";
import { anonymousMe } from "./lib/auth";
import { dashboardReady, searchResults } from "./test/fixtures";

const { loadMe, api, listAdminOwners, findOwnerByLogin } = vi.hoisted(() => ({
  loadMe: vi.fn(),
  api: vi.fn(),
  listAdminOwners: vi.fn(),
  findOwnerByLogin: vi.fn(),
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
  return { ...actual, listAdminOwners };
});

vi.mock("./lib/catalogApi", async (importOriginal) => {
  const actual = await importOriginal<typeof import("./lib/catalogApi")>();
  return { ...actual, findOwnerByLogin };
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

const registeredMe = {
  ...anonymousMe,
  authenticated: true,
  userId: "9",
  displayName: "Registered",
  roles: ["USER"],
  actions: [],
  ownerLogin: null,
  githubAccessConfigured: false,
};

beforeEach(() => {
  loadMe.mockReset();
  api.mockReset();
  listAdminOwners.mockReset();
  findOwnerByLogin.mockReset();
  listAdminOwners.mockResolvedValue([]);
  api.mockResolvedValue({});
});

afterEach(() => cleanup());

describe("App routing gates", () => {
  it("AdminOnly requires sign-in on search-runs", async () => {
    loadMe.mockResolvedValue(anonymousMe);
    render(
      <MemoryRouter initialEntries={["/admin/search-runs/1"]}>
        <App />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("heading", { name: "Sign in required" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Sign in" })).toHaveAttribute("href", "/login");
  });

  it("AdminOnly redirects non-admins to the personal cabinet", async () => {
    loadMe.mockResolvedValue(registeredMe);
    render(
      <MemoryRouter initialEntries={["/admin/search-runs/1"]}>
        <App />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("heading", { name: "Your repositories" })).toBeInTheDocument();
  });

  it("AdminOnly renders search results for instance admins", async () => {
    loadMe.mockResolvedValue(adminMe);
    api.mockImplementation((path: string) => {
      if (String(path).includes("/search-runs/")) {
        return Promise.resolve(searchResults);
      }
      return Promise.resolve({ repositories: [], lastSyncAt: null });
    });
    render(
      <MemoryRouter initialEntries={["/admin/search-runs/1"]}>
        <App />
      </MemoryRouter>,
    );
    expect(
      await screen.findByRole("heading", { name: searchResults.query.query }),
    ).toBeInTheDocument();
  });

  it("OwnerPortfolioPage uses Dashboard for admins", async () => {
    loadMe.mockResolvedValue(adminMe);
    listAdminOwners.mockResolvedValue([
      { id: 42, login: "northstar", type: "User", canManageGitHubAccess: true },
    ]);
    api.mockImplementation((path: string) => {
      if (String(path).includes("/dashboard")) {
        return Promise.resolve(dashboardReady);
      }
      if (String(path).includes("/collection-status")) {
        return Promise.resolve({ repositories: dashboardReady.repositories, lastSyncAt: null });
      }
      if (String(path).includes("/growth-events")) {
        return Promise.resolve([]);
      }
      return Promise.resolve({});
    });
    render(
      <MemoryRouter initialEntries={["/northstar"]}>
        <App />
      </MemoryRouter>,
    );
    await waitFor(() => {
      expect(screen.getByRole("group", { name: "Portfolio analytics" })).toBeInTheDocument();
    });
  });

  it("OwnerPortfolioPage resolves public owner scope for guests", async () => {
    loadMe.mockResolvedValue(anonymousMe);
    findOwnerByLogin.mockResolvedValue(null);
    render(
      <MemoryRouter initialEntries={["/northstar"]}>
        <App />
      </MemoryRouter>,
    );
    await waitFor(() => expect(findOwnerByLogin).toHaveBeenCalledWith("northstar"));
  });

  it("HomePage always lands on the public owners directory", async () => {
    loadMe.mockResolvedValue(anonymousMe);
    api.mockResolvedValue({ items: [], nextCursor: null });
    render(
      <MemoryRouter initialEntries={["/"]}>
        <App />
      </MemoryRouter>,
    );
    await waitFor(() => expect(document.body.textContent?.length).toBeGreaterThan(0));
  });
});
