import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AuthProvider } from "../lib/AuthContext";
import { anonymousMe } from "../lib/auth";
import { OwnerAdminGate } from "./OwnerAdminGate";

const { loadMe, listAdminOwners } = vi.hoisted(() => ({
  loadMe: vi.fn(),
  listAdminOwners: vi.fn(),
}));

vi.mock("../lib/auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/auth")>();
  return { ...actual, loadMe };
});

vi.mock("../lib/ownerGitHubAccessApi", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/ownerGitHubAccessApi")>();
  return { ...actual, listAdminOwners };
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

function mount(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <Routes>
          <Route
            path="/admin/owners/:owner/github-access"
            element={
              <OwnerAdminGate>
                <p>gated-ok</p>
              </OwnerAdminGate>
            }
          />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  );
}

beforeEach(() => {
  loadMe.mockReset();
  listAdminOwners.mockReset();
});

afterEach(() => cleanup());

describe("OwnerAdminGate", () => {
  it("shows checking while auth loads", async () => {
    loadMe.mockImplementation(() => new Promise(() => undefined));
    mount("/admin/owners/northstar/github-access");
    expect(await screen.findByRole("status")).toHaveTextContent("Checking access");
  });

  it("prompts guests to sign in with continue", async () => {
    loadMe.mockResolvedValue(anonymousMe);
    mount("/admin/owners/northstar/github-access");
    expect(await screen.findByRole("heading", { name: "Sign in required" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Sign in" })).toHaveAttribute(
      "href",
      "/login?continue=%2Fadmin%2Fowners%2Fnorthstar%2Fgithub-access",
    );
  });

  it("falls back to the entry continue path when the owner segment is blank", async () => {
    loadMe.mockResolvedValue(anonymousMe);
    render(
      <MemoryRouter initialEntries={["/admin/owners/%20/github-access"]}>
        <AuthProvider>
          <Routes>
            <Route
              path="/admin/owners/:owner/github-access"
              element={
                <OwnerAdminGate>
                  <p>gated-ok</p>
                </OwnerAdminGate>
              }
            />
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("heading", { name: "Sign in required" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Sign in" })).toHaveAttribute(
      "href",
      "/login?continue=%2Fadmin%2Fgithub-access",
    );
  });

  it("denies when the owner is not manageable", async () => {
    loadMe.mockResolvedValue(adminMe);
    listAdminOwners.mockResolvedValue([
      { id: 1, login: "other", type: "USER", canManageGitHubAccess: true },
    ]);
    mount("/admin/owners/northstar/github-access");
    expect(
      await screen.findByRole("heading", { name: "GitHub access unavailable" }),
    ).toBeInTheDocument();
  });

  it("denies when admin-owners fails", async () => {
    loadMe.mockResolvedValue(adminMe);
    listAdminOwners.mockRejectedValue(new Error("down"));
    mount("/admin/owners/northstar/github-access");
    expect(
      await screen.findByRole("heading", { name: "GitHub access unavailable" }),
    ).toBeInTheDocument();
  });

  it("allows when canManageGitHubAccess matches the route owner", async () => {
    loadMe.mockResolvedValue(adminMe);
    listAdminOwners.mockResolvedValue([
      { id: 1, login: "NorthStar", type: "USER", canManageGitHubAccess: true },
    ]);
    mount("/admin/owners/northstar/github-access");
    await waitFor(() => expect(screen.getByText("gated-ok")).toBeInTheDocument());
  });

  it("ignores stale admin-owners responses after unmount", async () => {
    loadMe.mockResolvedValue(adminMe);
    let resolveOwners: (value: unknown) => void = () => undefined;
    listAdminOwners.mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveOwners = resolve;
        }),
    );
    const view = mount("/admin/owners/northstar/github-access");
    expect(await screen.findByRole("status")).toHaveTextContent("Checking access");
    view.unmount();
    resolveOwners([{ id: 1, login: "northstar", type: "USER", canManageGitHubAccess: true }]);
    // No throw / no update after unmount.
  });

  it("denies when the owner path segment is empty", async () => {
    loadMe.mockResolvedValue(adminMe);
    listAdminOwners.mockResolvedValue([
      { id: 1, login: "northstar", type: "USER", canManageGitHubAccess: true },
    ]);
    render(
      <MemoryRouter initialEntries={["/admin/owners/%20/github-access"]}>
        <AuthProvider>
          <Routes>
            <Route
              path="/admin/owners/:owner/github-access"
              element={
                <OwnerAdminGate>
                  <p>gated-ok</p>
                </OwnerAdminGate>
              }
            />
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(
      await screen.findByRole("heading", { name: "GitHub access unavailable" }),
    ).toBeInTheDocument();
  });

  it("denies when the matching owner lacks canManageGitHubAccess", async () => {
    loadMe.mockResolvedValue(adminMe);
    listAdminOwners.mockResolvedValue([
      { id: 1, login: "northstar", type: "USER", canManageGitHubAccess: false },
    ]);
    mount("/admin/owners/northstar/github-access");
    expect(
      await screen.findByRole("heading", { name: "GitHub access unavailable" }),
    ).toBeInTheDocument();
  });
});
