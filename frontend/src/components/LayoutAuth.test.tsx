import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Link, MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import { ApiError } from "../lib/api";
import { AuthProvider } from "../lib/AuthContext";
import { anonymousMe } from "../lib/auth";
import { TOKEN_MISSING } from "../lib/githubAccess";
import { dashboardReady } from "../test/fixtures";
import { Layout } from "./Layout";

function LocationProbe() {
  const location = useLocation();
  return <p data-testid="path">{location.pathname}</p>;
}

const { api, loadMe, signOut } = vi.hoisted(() => ({
  api: vi.fn(),
  loadMe: vi.fn(),
  signOut: vi.fn(),
}));

vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/api")>();
  return { ...actual, api };
});

vi.mock("../lib/auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/auth")>();
  return { ...actual, loadMe, signOut };
});

const adminMe = {
  ...anonymousMe,
  authenticated: true,
  userId: "1",
  displayName: "Mock Admin",
  roles: ["USER", "ADMIN"],
  actions: ["MUTATE"],
  ownerLogin: "Alpha",
};

const registeredMe = {
  ...anonymousMe,
  authenticated: true,
  userId: "2",
  displayName: "Mock User",
  roles: ["USER"],
  actions: [],
};

/** Alpha for menu hrefs + KHolodilin so Collect matches dashboardReady fixtures. */
const adminOwnersForFixtures = [
  { id: 1, login: "Alpha", type: "USER", canManageGitHubAccess: true },
  { id: 2, login: "KHolodilin", type: "USER", canManageGitHubAccess: true },
];

function resolveAdminApi(path: string, owners = adminOwnersForFixtures) {
  if (String(path).includes("/api/v1/me/admin-owners")) {
    return Promise.resolve(owners);
  }
  return Promise.resolve(dashboardReady);
}

describe("Layout auth chrome", () => {
  it("uses the current owner assignment at each repaint, even when own selection is empty", async () => {
    const user = userEvent.setup();
    const assignment = { id: 2, login: "northstar", type: "USER", canManageGitHubAccess: true };
    let resolveOwners!: (value: (typeof assignment)[]) => void;
    loadMe.mockResolvedValue(adminMe);
    api.mockImplementation((path: string) => {
      if (path === "/api/v1/me/admin-owners") {
        return new Promise((resolve) => {
          resolveOwners = resolve;
        });
      }
      if (path === "/api/v1/admin/system/status") {
        return Promise.resolve({ tokenState: "MISSING" });
      }
      return Promise.resolve({ lastSyncAt: null, repositories: [] });
    });
    render(
      <MemoryRouter initialEntries={["/NORTHSTAR"]}>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route
                path="*"
                element={
                  <>
                    <Link to="/atlas-18/core">Foreign repo</Link>
                    <Link to="/NORTHSTAR">Own portfolio</Link>
                    <LocationProbe />
                  </>
                }
              />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    const collect = () =>
      screen.queryByRole("menuitem", { name: /collect|select repositories first/i });
    expect(collect()).not.toBeInTheDocument();
    expect(screen.queryByText(TOKEN_MISSING)).not.toBeInTheDocument();
    await act(() => {
      resolveOwners([assignment]);
      return Promise.resolve();
    });
    expect(screen.getByRole("menuitem", { name: "Select repositories first" })).toBeDisabled();
    expect(screen.getByText(TOKEN_MISSING)).toBeVisible();

    // Click without a pointer-down so the existing menu stays open through the route repaint.
    fireEvent.click(screen.getByRole("link", { name: "Foreign repo" }));
    expect(screen.getByTestId("path")).toHaveTextContent("/atlas-18/core");
    expect(screen.getByRole("menu")).toBeVisible();
    expect(collect()).not.toBeInTheDocument();
    expect(screen.queryByText(TOKEN_MISSING)).not.toBeInTheDocument();
    expect(screen.queryByText("No successful sync yet")).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("link", { name: "Own portfolio" }));
    expect(screen.getByRole("menuitem", { name: "Select repositories first" })).toBeDisabled();
    expect(await screen.findByText(TOKEN_MISSING)).toBeVisible();
  });

  it("does not fall back to global ADMIN or ownerLogin if owner assignments fail", async () => {
    const user = userEvent.setup();
    loadMe.mockResolvedValue(adminMe);
    api.mockImplementation((path: string) => {
      if (path === "/api/v1/me/admin-owners") {
        return Promise.reject(new ApiError(503, "Owner assignments unavailable"));
      }
      return Promise.resolve(
        path === "/api/v1/admin/system/status" ? { tokenState: "MISSING" } : dashboardReady,
      );
    });
    render(
      <MemoryRouter initialEntries={["/Alpha"]}>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/:owner" element={<p>Stored analytics</p>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByText("Stored analytics")).toBeVisible();
    expect(screen.getByRole("menuitem", { name: "Sign out" })).toBeVisible();
    expect(
      screen.queryByRole("menuitem", { name: /collect|select repositories first/i }),
    ).not.toBeInTheDocument();
    expect(screen.queryByText(TOKEN_MISSING)).not.toBeInTheDocument();
  });

  it("keeps only the account menu in the header and roles the menu items", async () => {
    const user = userEvent.setup();
    api.mockResolvedValue(dashboardReady);
    loadMe.mockResolvedValue(anonymousMe);
    render(
      <MemoryRouter>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/" element={<p>home</p>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("link", { name: "Sign in with GitHub" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Dashboard" })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Repositories" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Account menu" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Collect/ })).not.toBeInTheDocument();
    cleanup();

    loadMe.mockResolvedValue(registeredMe);
    render(
      <MemoryRouter>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/" element={<p>home</p>} />
              <Route path="/admin/repositories" element={<p>repos</p>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByText("Mock User")).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: "Repositories" })).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: "GitHub access" })).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: "Sign out" })).toBeInTheDocument();
    expect(screen.queryByRole("menuitem", { name: /Collect/ })).not.toBeInTheDocument();
    expect(screen.queryByRole("menuitem", { name: "Sign in" })).not.toBeInTheDocument();
    expect(screen.queryByRole("menuitem", { name: "My repositories" })).not.toBeInTheDocument();
    expect(screen.queryByRole("menuitem", { name: "Owner repositories" })).not.toBeInTheDocument();
    cleanup();

    loadMe.mockResolvedValue(adminMe);
    api.mockImplementation((path: string) => resolveAdminApi(path));
    render(
      <MemoryRouter>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/" element={<p>home</p>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("button", { name: "Account menu" })).toBeInTheDocument();
    expect(screen.queryByText("Mock Admin")).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Collect/ })).not.toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Account menu" }));
    expect(screen.getByText("Mock Admin")).toBeInTheDocument();
    expect(screen.getByText("Administrator")).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: "Repositories" })).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: "GitHub access" })).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: "Badges" })).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: "Repositories" })).toHaveAttribute(
      "href",
      "/admin/owners/Alpha/repositories",
    );
    expect(screen.getByRole("menuitem", { name: "GitHub access" })).toHaveAttribute(
      "href",
      "/admin/github-access",
    );
    expect(screen.getByRole("menuitem", { name: "Badges" })).toHaveAttribute(
      "href",
      "/admin/owners/Alpha/badges",
    );
    expect(screen.queryByRole("menuitem", { name: "My repositories" })).not.toBeInTheDocument();
    expect(screen.queryByRole("menuitem", { name: "My GitHub access" })).not.toBeInTheDocument();
    expect(screen.queryByRole("menuitem", { name: "Owner repositories" })).not.toBeInTheDocument();
    expect(screen.queryByRole("menuitem", { name: "Owner GitHub access" })).not.toBeInTheDocument();
    expect(
      screen.getByRole("menuitem", { name: "Repositories" }).querySelector("svg"),
    ).toBeTruthy();
    expect(
      screen.getByRole("menuitem", { name: "GitHub access" }).querySelector("svg"),
    ).toBeTruthy();
    expect(screen.getByRole("menuitem", { name: "Badges" }).querySelector("svg")).toBeTruthy();
    expect(screen.getByRole("menuitem", { name: "Sign out" }).querySelector("svg")).toBeTruthy();
    expect(await screen.findByRole("menuitem", { name: /Collect/ })).toBeInTheDocument();
    signOut.mockResolvedValue(undefined);
    await user.click(screen.getByRole("menuitem", { name: "Sign out" }));
    await waitFor(() => expect(signOut).toHaveBeenCalled());
  });

  it("points GitHub access at the picker when several owners are manageable", async () => {
    const user = userEvent.setup();
    loadMe.mockResolvedValue(adminMe);
    api.mockImplementation((path: string) => {
      if (String(path).includes("/api/v1/me/admin-owners")) {
        return Promise.resolve([
          { id: 1, login: "Alpha", type: "USER", canManageGitHubAccess: true },
          { id: 2, login: "Beta", type: "USER", canManageGitHubAccess: true },
        ]);
      }
      return Promise.resolve(dashboardReady);
    });
    render(
      <MemoryRouter>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/" element={<p>home</p>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menuitem", { name: "GitHub access" })).toHaveAttribute(
      "href",
      "/admin/github-access",
    );
    cleanup();
  });

  it("keeps GitHub access for registered users without an admin owner", async () => {
    const user = userEvent.setup();
    api.mockResolvedValue(dashboardReady);
    loadMe.mockResolvedValue(registeredMe);
    render(
      <MemoryRouter>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/" element={<p>home</p>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menuitem", { name: "Repositories" })).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: "GitHub access" })).toHaveAttribute(
      "href",
      "/admin/github-access",
    );
    expect(screen.getByRole("menuitem", { name: "Sign out" }).querySelector("svg")).toBeTruthy();
  });

  it("points Repositories at the first manageable owner when me.ownerLogin is empty", async () => {
    const user = userEvent.setup();
    loadMe.mockResolvedValue({ ...registeredMe, ownerLogin: null });
    api.mockImplementation((path: string) => {
      if (String(path).includes("/api/v1/me/admin-owners")) {
        return Promise.resolve([
          { id: 9, login: "orbit", type: "USER", canManageGitHubAccess: true },
        ]);
      }
      return Promise.resolve(dashboardReady);
    });
    render(
      <MemoryRouter>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/" element={<p>home</p>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menuitem", { name: "Repositories" })).toHaveAttribute(
      "href",
      "/admin/owners/orbit/repositories",
    );
    expect(screen.getByRole("menuitem", { name: "Badges" })).toHaveAttribute(
      "href",
      "/admin/owners/orbit/badges",
    );
  });

  it("shows session expired when collect returns 401", async () => {
    const user = userEvent.setup();
    api.mockImplementation((path: string, init?: RequestInit) => {
      if (
        init?.method === "POST" &&
        (String(path).includes("/collections") || /\/collect(?:\?|$)/.test(String(path)))
      ) {
        return Promise.reject(new ApiError(401, "Authentication required"));
      }
      return resolveAdminApi(path);
    });
    loadMe.mockResolvedValue(adminMe);
    render(
      <MemoryRouter>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/" element={<p>home</p>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("button", { name: "Account menu" })).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Account menu" }));
    await user.click(await screen.findByRole("menuitem", { name: /Collect/ }));
    expect(await screen.findByText(/Session expired/)).toBeInTheDocument();
  });

  it("closes the account menu on Escape", async () => {
    const user = userEvent.setup();
    api.mockResolvedValue(dashboardReady);
    loadMe.mockResolvedValue(adminMe);
    render(
      <MemoryRouter>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/" element={<p>home</p>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByText("Mock Admin")).toBeInTheDocument();
    await user.keyboard("{Escape}");
    expect(screen.queryByText("Mock Admin")).not.toBeInTheDocument();
  });

  it("shows a direct Sign in with GitHub CTA for guests", async () => {
    api.mockResolvedValue(dashboardReady);
    loadMe.mockResolvedValue(anonymousMe);
    render(
      <MemoryRouter>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/" element={<p>home</p>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    const signIn = await screen.findByRole("link", { name: "Sign in with GitHub" });
    expect(signIn).toHaveAttribute("href", anonymousMe.loginUrl || "/login");
    expect(screen.queryByRole("menu")).not.toBeInTheDocument();
  });

  it("shows Administrator under the Mock Admin display name", async () => {
    const user = userEvent.setup();
    api.mockResolvedValue(dashboardReady);
    loadMe.mockResolvedValue(adminMe);
    render(
      <MemoryRouter>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/" element={<p>home</p>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByText("Mock Admin")).toBeInTheDocument();
    expect(screen.getByText("Administrator")).toBeInTheDocument();
  });

  it("navigates to home after Sign out from an admin shell", async () => {
    const user = userEvent.setup();
    api.mockResolvedValue(dashboardReady);
    loadMe.mockResolvedValue(adminMe);
    signOut.mockResolvedValue(undefined);
    render(
      <MemoryRouter initialEntries={["/admin/owners/northstar/badges"]}>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/admin/owners/:owner/badges" element={<LocationProbe />} />
              <Route path="/" element={<LocationProbe />} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByTestId("path")).toHaveTextContent("/admin/owners/northstar/badges");
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    await user.click(screen.getByRole("menuitem", { name: "Sign out" }));
    await waitFor(() => expect(signOut).toHaveBeenCalled());
    await waitFor(() => expect(screen.getByTestId("path")).toHaveTextContent("/"));
  });

  it("stays on a public owner page after Sign out", async () => {
    const user = userEvent.setup();
    api.mockResolvedValue(dashboardReady);
    loadMe.mockResolvedValue(adminMe);
    signOut.mockResolvedValue(undefined);
    render(
      <MemoryRouter initialEntries={["/northstar"]}>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/:owner" element={<LocationProbe />} />
              <Route path="/" element={<LocationProbe />} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByTestId("path")).toHaveTextContent("/northstar");
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    await user.click(screen.getByRole("menuitem", { name: "Sign out" }));
    await waitFor(() => expect(signOut).toHaveBeenCalled());
    await waitFor(() => expect(screen.getByTestId("path")).toHaveTextContent("/northstar"));
  });

  it("scopes the Badges menu link to the current owner and repository", async () => {
    const user = userEvent.setup();
    api.mockResolvedValue(dashboardReady);
    loadMe.mockResolvedValue(adminMe);
    render(
      <MemoryRouter initialEntries={["/Alpha/demo"]}>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/:owner/:repository" element={<p>repo</p>} />
              <Route path="/admin/owners/:owner/badges" element={<p>badges</p>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menuitem", { name: "Badges" })).toHaveAttribute(
      "href",
      "/admin/owners/Alpha/badges?repository=demo",
    );
    cleanup();

    render(
      <MemoryRouter initialEntries={["/Alpha"]}>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/:owner" element={<p>owner</p>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menuitem", { name: "Badges" })).toHaveAttribute(
      "href",
      "/admin/owners/Alpha/badges",
    );
    cleanup();

    render(
      <MemoryRouter initialEntries={["/admin/owners/Alpha/badges"]}>
        <AuthProvider>
          <Routes>
            <Route element={<Layout />}>
              <Route path="/admin/owners/:owner/badges" element={<p>badges</p>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menuitem", { name: "Badges" })).toHaveAttribute(
      "href",
      "/admin/owners/Alpha/badges",
    );
  });
});
