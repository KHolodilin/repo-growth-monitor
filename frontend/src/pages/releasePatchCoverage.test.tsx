import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../lib/api";
import { AuthProvider } from "../lib/AuthContext";
import { anonymousMe } from "../lib/auth";
import { repository, searchHistory, traffic } from "../test/fixtures";
import { respondCatalogResolve } from "../test/repoRoutes";
import { respondTrafficResources } from "../test/trafficResources";
import { GitHubAccessPage } from "./GitHubAccessPage";
import { RepositoriesPage } from "./RepositoriesPage";
import { RepositoryDetailsPage } from "./RepositoryDetailsPage";

const { api, loadMe, getOwnerGitHubAccess, listAdminOwners } = vi.hoisted(() => ({
  api: vi.fn(),
  loadMe: vi.fn(),
  getOwnerGitHubAccess: vi.fn(),
  listAdminOwners: vi.fn(),
}));

vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/api")>();
  return { ...actual, api };
});

vi.mock("../lib/auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/auth")>();
  return { ...actual, loadMe };
});

vi.mock("../lib/ownerGitHubAccessApi", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/ownerGitHubAccessApi")>();
  return { ...actual, getOwnerGitHubAccess, listAdminOwners };
});

afterEach(() => cleanup());
beforeEach(() => {
  api.mockReset();
  loadMe.mockReset();
  getOwnerGitHubAccess.mockReset();
  listAdminOwners.mockReset();
  loadMe.mockResolvedValue({ ...anonymousMe, authenticated: true, username: "admin" });
});

describe("release patch coverage gaps", () => {
  it("surfaces repository resolve failures on the public owner route", async () => {
    api.mockImplementation((path: unknown) => {
      const url = String(path);
      if (url.includes("/api/v1/owners?login=")) {
        return Promise.reject(new Error("resolve failed"));
      }
      const catalog = respondCatalogResolve(url);
      if (catalog) return Promise.resolve(catalog);
      return Promise.resolve([]);
    });

    render(
      <MemoryRouter initialEntries={["/acme/missing"]}>
        <Routes>
          <Route path="/:owner/:repository" element={<RepositoryDetailsPage />} />
        </Routes>
      </MemoryRouter>,
    );

    expect(await screen.findByText("resolve failed")).toBeInTheDocument();
  });

  it("records repository list load failures", async () => {
    api.mockImplementation((path: unknown) => {
      const url = String(path);
      if (url.includes("/admin/repositories")) {
        return Promise.reject(new Error("list failed"));
      }
      return Promise.resolve([]);
    });

    render(
      <MemoryRouter initialEntries={["/admin/repositories"]}>
        <Routes>
          <Route path="/admin/repositories" element={<RepositoriesPage />} />
        </Routes>
      </MemoryRouter>,
    );

    expect(await screen.findByText("list failed")).toBeInTheDocument();
  });

  it("shows a missing-owner error when GitHub access has a blank owner", async () => {
    listAdminOwners.mockResolvedValue([]);
    render(
      <AuthProvider>
        <MemoryRouter initialEntries={["/admin/owners/%20/github-access"]}>
          <Routes>
            <Route path="/admin/owners/:owner/github-access" element={<GitHubAccessPage />} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>,
    );

    await waitFor(() => {
      expect(screen.getByText("Owner is required.")).toBeInTheDocument();
    });
  });

  it("keeps repository details usable when search history is already present", async () => {
    api.mockImplementation((path: unknown) => {
      const url = String(path);
      const catalog = respondCatalogResolve(url);
      if (catalog) return Promise.resolve(catalog);
      if (url.endsWith("/repositories/13")) return Promise.resolve(repository);
      if (url.includes("/admin/repositories")) return Promise.resolve([repository]);
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) return Promise.resolve(trafficBundle);
      if (url.includes("search-queries")) return Promise.resolve([searchHistory]);
      if (url.includes("topic-watches")) return Promise.resolve([]);
      if (url.includes("growth-events")) return Promise.resolve([]);
      return Promise.resolve([]);
    });

    render(
      <MemoryRouter initialEntries={["/admin/repositories/13"]}>
        <Routes>
          <Route path="/admin/repositories/:id" element={<RepositoryDetailsPage />} />
        </Routes>
      </MemoryRouter>,
    );

    expect(await screen.findByRole("link", { name: "GitHub Traffic" })).toBeInTheDocument();
  });

  it("treats forbidden GitHub access loads as a page error", async () => {
    getOwnerGitHubAccess.mockRejectedValue(new ApiError(403, "Admin role required"));
    listAdminOwners.mockResolvedValue([]);
    render(
      <AuthProvider>
        <MemoryRouter initialEntries={["/admin/owners/acme/github-access"]}>
          <Routes>
            <Route path="/admin/owners/:owner/github-access" element={<GitHubAccessPage />} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>,
    );

    expect(await screen.findByText("Admin role required")).toBeInTheDocument();
  });
});
