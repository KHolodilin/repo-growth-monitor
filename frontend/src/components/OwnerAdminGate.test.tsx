import { cleanup, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AuthProvider } from "../lib/AuthContext";
import { anonymousMe } from "../lib/auth";
import { Layout } from "./Layout";
import { OwnerAdminGate } from "./OwnerAdminGate";

const { api, loadMe, listAdminOwners } = vi.hoisted(() => ({
  api: vi.fn(),
  loadMe: vi.fn(),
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
          <Route element={<Layout />}>
            <Route
              path="/admin/owners/:owner/github-access"
              element={
                <OwnerAdminGate>
                  <p>gated-ok</p>
                </OwnerAdminGate>
              }
            />
          </Route>
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  );
}

beforeEach(() => {
  loadMe.mockReset();
  listAdminOwners.mockReset();
  api.mockImplementation((path: string) =>
    Promise.resolve(
      path === "/api/v1/collection-status"
        ? { lastSyncAt: "2026-12-04T17:57:00Z", repositories: [] }
        : {
            tokenState: "OK",
            planner: { timezone: "Europe/Moscow", from: "06:00", to: "18:00", open: false },
          },
    ),
  );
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
    mount("/admin/owners/%20/github-access");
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
    const user = userEvent.setup();
    loadMe.mockResolvedValue(adminMe);
    listAdminOwners.mockRejectedValue(new Error("down"));
    mount("/admin/owners/northstar/github-access");
    expect(
      await screen.findByRole("heading", { name: "GitHub access unavailable" }),
    ).toBeInTheDocument();
    const footer = within(screen.getByRole("contentinfo"));
    await user.click(footer.getByRole("button", { name: "About data" }));
    expect(footer.getByText(/Data is collected once per day/)).toBeVisible();
    expect(
      footer.queryByText(/Last sync|No successful sync yet|Outside auto-collect|Auto-collect runs/),
    ).not.toBeInTheDocument();
  });

  it("reveals the management screen and private footer from the same access result", async () => {
    loadMe.mockResolvedValue(adminMe);
    let resolveOwners: (value: unknown) => void = () => undefined;
    listAdminOwners.mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveOwners = resolve;
        }),
    );
    mount("/admin/owners/northstar/github-access");
    await waitFor(() => expect(listAdminOwners).toHaveBeenCalledTimes(1));
    const footer = within(screen.getByRole("contentinfo"));
    expect(
      footer.queryByText(/Last sync|No successful sync yet|Outside auto-collect/),
    ).not.toBeInTheDocument();
    resolveOwners([{ id: 1, login: "NorthStar", type: "USER", canManageGitHubAccess: true }]);
    expect(await screen.findByText("gated-ok")).toBeVisible();
    expect(footer.getByText(/Last sync: Dec 4/)).toBeVisible();
    expect(footer.getByText(/Outside auto-collect window/)).toBeVisible();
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
    await waitFor(() => expect(listAdminOwners).toHaveBeenCalledTimes(1));
    view.unmount();
    resolveOwners([{ id: 1, login: "northstar", type: "USER", canManageGitHubAccess: true }]);
    // No throw / no update after unmount.
  });

  it("denies when the owner path segment is empty", async () => {
    loadMe.mockResolvedValue(adminMe);
    listAdminOwners.mockResolvedValue([
      { id: 1, login: "northstar", type: "USER", canManageGitHubAccess: true },
    ]);
    mount("/admin/owners/%20/github-access");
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
