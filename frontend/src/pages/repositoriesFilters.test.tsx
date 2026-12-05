import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { Layout } from "../components/Layout";
import { TOKEN_MISSING, TOKEN_REJECTED, TRAFFIC_PERMISSION } from "../lib/githubAccess";
import { adminOwnersFixture, dashboardReady, repository, traffic } from "../test/fixtures";
import { respondTrafficResources } from "../test/trafficResources";
import { DashboardPage } from "./DashboardPage";
import { RepositoriesPage } from "./RepositoriesPage";
import { RepositoryDetailsPage } from "./RepositoryDetailsPage";

const { api } = vi.hoisted(() => ({ api: vi.fn() }));
vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/api")>();
  return { ...actual, api };
});

const tracked = { ...repository, accessible: true, trafficPermissionMissing: false };
const privateRepo = {
  ...repository,
  id: 8,
  name: "secret",
  fullName: "KHolodilin/secret",
  visibility: "PRIVATE",
  trackingEnabled: true,
  accessible: true,
  trafficPermissionMissing: false,
};
const untracked = {
  ...repository,
  id: 10,
  name: "extra",
  fullName: "Other/extra",
  trackingEnabled: false,
  accessible: true,
  owner: { ...repository.owner, login: "Other" },
};
const lost = {
  ...repository,
  id: 9,
  name: "gone",
  fullName: "KHolodilin/gone",
  trackingEnabled: true,
  accessible: false,
  trafficPermissionMissing: true,
};

const listed = [tracked, privateRepo, untracked, lost];

function publicationPolicy() {
  return {
    dashboard: true,
    traffic: true,
    stats: true,
    search: true,
    topics: true,
    growthEvents: true,
  };
}

function publicationView(repositoryId: number) {
  return {
    repositoryId,
    ownerId: tracked.owner.id,
    canonicalPath: "/KHolodilin/repo-growth-monitor",
    revision: 1,
    configured: publicationPolicy(),
    effective: publicationPolicy(),
    visibility: "PUBLIC",
    visibilityVerifiedAt: "2026-12-05T00:00:00Z",
    publishable: true,
    blockReasons: [],
    allowedActions: ["PREVIEW_IMPACT", "UPDATE"],
  };
}

function renderRepos() {
  return render(
    <MemoryRouter>
      <RepositoriesPage />
    </MemoryRouter>,
  );
}

describe("repository filters", () => {
  beforeEach(() => {
    sessionStorage.clear();
    api.mockReset();
  });

  it("filters the saved list and changes tracking for the rows on screen", async () => {
    const user = userEvent.setup();
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (url.includes("/system/status")) {
        return Promise.resolve({ tokenState: "OK", rateLimitReset: null });
      }
      if (url.includes("/tracking")) {
        const id = Number(url.match(/repositories\/(\d+)/)?.[1]);
        const repo = listed.find((item) => item.id === id) ?? tracked;
        return Promise.resolve({ ...repo, trackingEnabled: !repo.trackingEnabled });
      }
      return Promise.resolve(listed);
    });
    renderRepos();
    expect(await screen.findByText("Tracking 3 of 4")).toBeInTheDocument();
    expect(screen.getByText(tracked.fullName)).toBeInTheDocument();
    expect(screen.queryByText(privateRepo.fullName)).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "1 private hidden" })).toBeInTheDocument();
    expect(screen.getByText(/The token can no longer see this repository/)).toBeInTheDocument();
    expect(screen.getByText(TRAFFIC_PERMISSION)).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "1 private hidden" }));
    expect(screen.getByText(privateRepo.fullName)).toBeInTheDocument();
    expect(
      screen.getByText(/Public search and topics do not rank this repository/),
    ).toBeInTheDocument();
    expect(sessionStorage.getItem("rgm.repositories.visibility")).toBe("private");

    await user.click(
      within(screen.getByRole("group", { name: "Visibility" })).getByRole("button", {
        name: "Private",
      }),
    );
    await user.click(
      within(screen.getByRole("group", { name: "Visibility" })).getByRole("button", {
        name: "Public",
      }),
    );
    expect(screen.queryByText(privateRepo.fullName)).not.toBeInTheDocument();
    await user.click(
      within(screen.getByRole("group", { name: "Visibility" })).getByRole("button", {
        name: "All",
      }),
    );
    await user.click(
      within(screen.getByRole("group", { name: "Tracking" })).getByRole("button", { name: "All" }),
    );
    await user.type(screen.getByLabelText("Search repositories"), "other");
    expect(screen.getByText(untracked.fullName)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Start tracking (1)" }));
    expect(await screen.findByText("Tracking 4 of 4")).toBeInTheDocument();

    vi.spyOn(window, "confirm").mockReturnValueOnce(false);
    await user.clear(screen.getByLabelText("Search repositories"));
    await user.click(screen.getByRole("button", { name: "No access" }));
    const trackingCalls = () =>
      api.mock.calls.filter((call) => String(call[0]).includes("/tracking")).length;
    const beforeCancel = trackingCalls();
    await user.click(screen.getByRole("button", { name: "Stop tracking (1)" }));
    expect(trackingCalls()).toBe(beforeCancel);
    vi.spyOn(window, "confirm").mockReturnValueOnce(true);
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (url.includes("/tracking")) {
        return Promise.resolve({ ...lost, trackingEnabled: false });
      }
      return Promise.resolve(listed);
    });
    await user.click(screen.getByRole("button", { name: "Stop tracking (1)" }));
    expect(await screen.findByText("Tracking 3 of 4")).toBeInTheDocument();
    vi.spyOn(window, "confirm").mockRestore();
  });

  it("reads saved data and refreshes only through an explicit POST", async () => {
    const user = userEvent.setup();
    let refreshed = false;
    const calls: string[] = [];
    api.mockImplementation((path: string) => {
      const url = String(path);
      calls.push(url);
      if (url.includes("/system/status")) {
        return Promise.resolve({ tokenState: "OK", rateLimitReset: null });
      }
      if (url.endsWith("/admin/repositories/refresh")) {
        refreshed = true;
        return Promise.resolve([]);
      }
      return Promise.resolve(refreshed ? [{ ...tracked, trackingEnabled: false }] : []);
    });
    renderRepos();
    expect(
      await screen.findByText(
        "No repositories yet. Add a vault credential and refresh from GitHub.",
      ),
    ).toBeInTheDocument();
    expect(api).not.toHaveBeenCalledWith("/api/v1/admin/repositories/refresh", expect.anything());
    await user.click(screen.getByRole("button", { name: "Refresh from GitHub" }));
    expect(await screen.findByText(tracked.fullName)).toBeInTheDocument();
    expect(api).toHaveBeenCalledWith("/api/v1/admin/repositories/refresh", { method: "POST" });
    expect(calls.filter((url) => url.includes("refresh=true"))).toHaveLength(0);
    expect(screen.getByRole("button", { name: "All", pressed: true })).toBeInTheDocument();

    api.mockImplementation((path: string) => {
      if (String(path).includes("/system/status")) {
        return Promise.resolve({ tokenState: "MISSING", rateLimitReset: null });
      }
      return Promise.resolve([]);
    });
    const empty = renderRepos();
    expect(
      await screen.findByText(
        "No repositories yet. Add a vault credential and refresh from GitHub.",
      ),
    ).toBeInTheDocument();
    empty.unmount();
  });

  it("shows token banners and does not start collection", async () => {
    api.mockImplementation((path: string) => {
      if (String(path).includes("/me/admin-owners")) {
        return Promise.resolve(adminOwnersFixture);
      }
      if (String(path).includes("/system/status")) {
        return Promise.resolve({ tokenState: "MISSING", rateLimitReset: null });
      }
      return Promise.resolve(dashboardReady);
    });
    const missing = render(
      <MemoryRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<p>home</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByText(TOKEN_MISSING)).toBeInTheDocument();
    expect(screen.getByText("No GitHub token")).toBeInTheDocument();
    await waitFor(() => expect(document.title).toBe("Repo Growth Monitor — no token"));
    fireEvent.click(screen.getByRole("button", { name: "Account menu" }));
    expect(await screen.findByRole("menuitem", { name: "Collect 1 repository" })).toBeDisabled();
    fireEvent.click(screen.getByRole("menuitem", { name: "Collect 1 repository" }));
    expect(api).not.toHaveBeenCalledWith(expect.stringContaining("/collect"), expect.anything());
    missing.unmount();

    api.mockImplementation((path: string) => {
      if (String(path).includes("/system/status")) {
        return Promise.resolve({ tokenState: "REJECTED", rateLimitReset: null });
      }
      if (String(path).includes("/admin/repositories")) {
        return Promise.resolve([lost]);
      }
      return Promise.resolve(dashboardReady);
    });
    renderRepos();
    expect(await screen.findByText(lost.fullName)).toBeInTheDocument();
    expect(screen.queryByText(/can no longer see/)).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Refresh from GitHub" })).toBeDisabled();

    api.mockImplementation((path: string) => {
      if (String(path).includes("/system/status")) {
        return Promise.resolve({ tokenState: "RATE_LIMITED", rateLimitReset: "not-a-date" });
      }
      return Promise.resolve(dashboardReady);
    });
    render(
      <MemoryRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<p>home</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    expect(
      await screen.findByText("Collection continues after the rate limit resets."),
    ).toBeInTheDocument();
  });

  it("shows internal repositories, portfolio marks, and a rejected token on the repository page", async () => {
    const user = userEvent.setup();
    const internal = {
      ...tracked,
      id: 11,
      name: "inside",
      fullName: "Org/inside",
      visibility: "INTERNAL",
    };
    api.mockImplementation((path: string) => {
      if (String(path).includes("/system/status")) {
        return Promise.resolve({ tokenState: "OK", rateLimitReset: null });
      }
      return Promise.resolve([tracked, internal]);
    });
    const list = renderRepos();
    expect(await screen.findByRole("button", { name: "Internal" })).toBeInTheDocument();
    expect(
      within(screen.getByRole("group", { name: "Visibility" })).getByRole("button", {
        name: "All",
      }),
    ).toHaveAttribute("aria-pressed", "true");
    await user.click(screen.getByRole("button", { name: "Not tracked" }));
    expect(screen.queryByText(tracked.fullName)).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Internal" }));
    await user.click(screen.getByRole("button", { name: "Tracked" }));
    expect(screen.getByText(internal.fullName)).toBeInTheDocument();
    expect(screen.queryByText(tracked.fullName)).not.toBeInTheDocument();
    list.unmount();

    api.mockImplementation((path: string) => {
      if (String(path).includes("/system/status")) {
        return Promise.resolve({ tokenState: "REJECTED", rateLimitReset: null });
      }
      if (
        String(path).includes("/api/v1/dashboard") ||
        String(path).includes("/api/v1/collection-status")
      ) {
        return Promise.resolve({
          ...dashboardReady,
          repositories: [
            {
              ...dashboardReady.repositories[0],
              accessible: false,
              trafficPermissionMissing: true,
            },
          ],
        });
      }
      return Promise.resolve(dashboardReady);
    });
    const portfolio = render(
      <MemoryRouter>
        <DashboardPage />
      </MemoryRouter>,
    );
    expect(await screen.findByText(repository.fullName)).toBeInTheDocument();
    expect(screen.queryByText(/can no longer see/)).not.toBeInTheDocument();
    portfolio.unmount();

    api.mockImplementation((path: string) => {
      const url = String(path);
      if (url.includes("/system/status")) {
        return Promise.resolve({ tokenState: "OK", rateLimitReset: "2026-10-16T18:00:00Z" });
      }
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve({
          ...repository,
          accessible: false,
          trafficPermissionMissing: true,
        });
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) {
        return Promise.resolve(trafficBundle);
      }
      return Promise.resolve([]);
    });
    const details = render(
      <MemoryRouter initialEntries={["/admin/repositories/13"]}>
        <Routes>
          <Route path="/admin/repositories/:id" element={<RepositoryDetailsPage />} />
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByText(/can no longer see this repository/)).toBeInTheDocument();
    expect(screen.getByText(TRAFFIC_PERMISSION)).toBeInTheDocument();
    details.unmount();

    api.mockImplementation((path: string) => {
      if (String(path).includes("/system/status")) {
        return Promise.resolve({ tokenState: "REJECTED", rateLimitReset: null });
      }
      return Promise.resolve(dashboardReady);
    });
    const rejected = render(
      <MemoryRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<p>home</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByText(TOKEN_REJECTED)).toBeInTheDocument();
    rejected.unmount();

    api.mockImplementation((path: string) => {
      if (String(path).includes("/system/status")) {
        return Promise.resolve({
          tokenState: "RATE_LIMITED",
          rateLimitReset: "2026-10-16T18:00:00Z",
        });
      }
      return Promise.resolve(dashboardReady);
    });
    const limited = render(
      <MemoryRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<p>later</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByText(/Collection continues after/)).toBeInTheDocument();
    limited.unmount();
  });

  it("reports tracking failures and keeps a blocked refresh on the saved list", async () => {
    const user = userEvent.setup();
    const hidden = {
      ...untracked,
      id: 12,
      fullName: "Other/hidden",
      accessible: false,
      trackingEnabled: false,
    };
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (url.includes("/system/status")) {
        return Promise.resolve({ tokenState: "OK", rateLimitReset: null });
      }
      if (url.includes("/tracking")) {
        return Promise.reject(new Error("tracking failed"));
      }
      if (url.includes("/publication/impact")) {
        return Promise.resolve({
          proposed: publicationPolicy(),
          revision: 1,
          affectedBadges: [],
          fingerprint: "ok",
        });
      }
      if (url.includes("/publication")) {
        const id = Number(url.match(/repositories\/(\d+)/)?.[1] ?? tracked.id);
        return Promise.resolve(publicationView(id));
      }
      return Promise.resolve([...listed, hidden]);
    });
    const page = renderRepos();
    expect(await screen.findByText("Tracking 3 of 5")).toBeInTheDocument();
    const confirm = vi.spyOn(window, "confirm").mockReturnValueOnce(false);
    const trackedButtons = screen.getAllByRole("button", { name: "Publication" });
    await user.click(trackedButtons[0]);
    const panel = screen.getByRole("region", {
      name: `${tracked.name} publication settings`,
    });
    const trackingCalls = () =>
      api.mock.calls.filter((call) => String(call[0]).includes("/tracking")).length;
    const beforeCancel = trackingCalls();
    await user.click(within(panel).getByRole("checkbox", { name: "Track repository" }));
    await user.click(within(panel).getByRole("button", { name: "Save" }));
    expect(confirm).toHaveBeenCalledWith(
      "Stop tracking this repository? Collection stops. Stored data stays.",
    );
    expect(trackingCalls()).toBe(beforeCancel);
    expect(within(panel).getByRole("checkbox", { name: "Track repository" })).not.toBeChecked();
    expect(
      screen
        .getAllByRole("checkbox", { name: "Tracked" })
        .some((box) => (box as HTMLInputElement).checked),
    ).toBe(true);
    confirm.mockReturnValueOnce(true);
    await user.click(within(panel).getByRole("button", { name: "Save" }));
    expect(await screen.findByText("tracking failed")).toBeInTheDocument();
    confirm.mockRestore();

    await user.click(
      within(screen.getByRole("group", { name: "Tracking" })).getByRole("button", { name: "All" }),
    );
    for (const box of screen.getAllByRole("checkbox", { name: "Not tracked" })) {
      expect(box).toBeDisabled();
    }

    await user.type(screen.getByRole("textbox", { name: "Search repositories" }), "other");
    await user.click(screen.getByRole("button", { name: /Start tracking/ }));
    expect(await screen.findByText("tracking failed")).toBeInTheDocument();
    page.unmount();
    sessionStorage.clear();

    api.mockImplementation((path: string) => {
      if (String(path).includes("/system/status")) {
        return Promise.resolve({ tokenState: "REJECTED", rateLimitReset: null });
      }
      return Promise.resolve(listed);
    });
    const blocked = renderRepos();
    expect(await screen.findByText(tracked.fullName)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Refresh from GitHub" })).toBeDisabled();
    expect(api).not.toHaveBeenCalledWith("/api/v1/admin/repositories?refresh=true");
    blocked.unmount();

    const getItem = vi.spyOn(Storage.prototype, "getItem").mockImplementation(() => {
      throw new Error("blocked");
    });
    const stored = renderRepos();
    expect(await screen.findByText(tracked.fullName)).toBeInTheDocument();
    stored.unmount();
    getItem.mockRestore();
    sessionStorage.clear();

    const setItem = vi.spyOn(Storage.prototype, "setItem").mockImplementation(() => {
      throw new Error("blocked");
    });
    renderRepos();
    await user.type(await screen.findByRole("textbox", { name: "Search repositories" }), "secret");
    expect(screen.getByRole("textbox", { name: "Search repositories" })).toHaveValue("secret");
    setItem.mockRestore();
  });

  it("stops repository collection when the token is rejected and shows an undated rate limit", async () => {
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (url.includes("/system/status")) {
        return Promise.resolve({ tokenState: "REJECTED", rateLimitReset: null });
      }
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve(repository);
      }
      const trafficBundle = respondTrafficResources(url, { ...traffic, lastCollection: undefined });
      if (trafficBundle !== undefined) {
        return Promise.resolve(trafficBundle);
      }
      return Promise.resolve([]);
    });
    const details = render(
      <MemoryRouter initialEntries={["/admin/repositories/13?tab=overview"]}>
        <Routes>
          <Route path="/admin/repositories/:id" element={<RepositoryDetailsPage />} />
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByText("No collection data yet.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Collect now" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Retry" })).not.toBeInTheDocument();
    expect(api).not.toHaveBeenCalledWith(expect.stringContaining("/collect"), expect.anything());
    details.unmount();

    let releaseDetails: (value: unknown) => void = () => undefined;
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (url.includes("/system/status")) {
        return new Promise((resolve) => {
          releaseDetails = resolve;
        });
      }
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve({ ...repository, accessible: true, trafficPermissionMissing: true });
      }
      const trafficBundle = respondTrafficResources(url, { ...traffic, lastCollection: undefined });
      if (trafficBundle !== undefined) {
        return Promise.resolve(trafficBundle);
      }
      return Promise.resolve([]);
    });
    const pendingDetails = render(
      <MemoryRouter initialEntries={["/admin/repositories/13?tab=overview"]}>
        <Routes>
          <Route path="/admin/repositories/:id" element={<RepositoryDetailsPage />} />
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByLabelText("Switch repository")).toHaveTextContent(repository.name);
    expect(screen.getByRole("navigation", { name: "Breadcrumb" })).toHaveTextContent(
      repository.name,
    );
    pendingDetails.unmount();
    releaseDetails({ tokenState: "OK", rateLimitReset: null });
    await new Promise((resolve) => setTimeout(resolve, 0));

    api.mockImplementation((path: string) => {
      if (String(path).includes("/system/status")) {
        return Promise.resolve({ tokenState: "RATE_LIMITED", rateLimitReset: null });
      }
      if (
        String(path).includes("/api/v1/dashboard") ||
        String(path).includes("/api/v1/collection-status")
      ) {
        return Promise.resolve(dashboardReady);
      }
      return Promise.resolve({ tokenState: "WEIRD" });
    });
    render(
      <MemoryRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<p>home</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    expect(
      await screen.findByText("Collection continues after the rate limit resets."),
    ).toBeInTheDocument();

    let releaseStatus: (value: unknown) => void = () => undefined;
    api.mockImplementation((path: string) => {
      if (String(path).includes("/system/status")) {
        return new Promise((resolve) => {
          releaseStatus = resolve;
        });
      }
      if (
        String(path).includes("/api/v1/dashboard") ||
        String(path).includes("/api/v1/collection-status")
      ) {
        return Promise.resolve({
          ...dashboardReady,
          repositories: [
            {
              ...dashboardReady.repositories[0],
              accessible: false,
              trafficPermissionMissing: true,
            },
          ],
        });
      }
      return Promise.resolve(dashboardReady);
    });
    const pending = render(
      <MemoryRouter>
        <DashboardPage />
      </MemoryRouter>,
    );
    expect(await screen.findByText(repository.fullName)).toBeInTheDocument();
    pending.unmount();
    releaseStatus({ tokenState: "OK", rateLimitReset: null });
    await new Promise((resolve) => setTimeout(resolve, 0));
  });

  it("updates the row when Publication Save turns tracking off", async () => {
    const user = userEvent.setup();
    const confirm = vi.spyOn(window, "confirm").mockReturnValue(true);
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (url.includes("/system/status")) {
        return Promise.resolve({ tokenState: "OK", rateLimitReset: null });
      }
      if (url.includes("/tracking")) {
        return Promise.resolve({ ...tracked, trackingEnabled: false });
      }
      if (url.includes("/publication/impact")) {
        return Promise.resolve({
          proposed: publicationPolicy(),
          revision: 1,
          affectedBadges: [],
          fingerprint: "ok",
        });
      }
      if (url.includes("/publication")) {
        return Promise.resolve(publicationView(tracked.id));
      }
      return Promise.resolve([tracked, privateRepo]);
    });
    renderRepos();
    expect(await screen.findByText(tracked.fullName)).toBeInTheDocument();
    await user.click(screen.getAllByRole("button", { name: "Publication" })[0]);
    const panel = screen.getByRole("region", {
      name: `${tracked.name} publication settings`,
    });
    await user.click(within(panel).getByRole("checkbox", { name: "Track repository" }));
    await user.click(within(panel).getByRole("button", { name: "Save" }));
    expect(await screen.findByText("Tracking 1 of 2")).toBeInTheDocument();
    confirm.mockRestore();
  });

  it("owner scope shows name-only rows, name search placeholder, and token CTA", async () => {
    api.mockImplementation((path: string) => {
      if (String(path).includes("/system/status")) {
        return Promise.resolve({ tokenState: "MISSING", rateLimitReset: null });
      }
      if (String(path).includes("/api/v1/me/admin-owners")) {
        return Promise.resolve([
          { id: 1, login: tracked.owner.login, type: "USER", canManageGitHubAccess: true },
        ]);
      }
      return Promise.resolve([tracked, privateRepo]);
    });
    const ownerLogin = tracked.owner.login;
    render(
      <MemoryRouter initialEntries={[`/admin/owners/${ownerLogin}/repositories`]}>
        <Routes>
          <Route path="/admin/owners/:owner/repositories" element={<RepositoriesPage />} />
        </Routes>
      </MemoryRouter>,
    );
    expect(
      await screen.findByRole("heading", { name: `${ownerLogin} repositories` }),
    ).toBeInTheDocument();
    expect(screen.getByPlaceholderText("name")).toBeInTheDocument();
    expect(screen.getByText(tracked.name)).toBeInTheDocument();
    expect(screen.queryByText(tracked.fullName)).not.toBeInTheDocument();
    expect(screen.getByText("Connect a GitHub token")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Open GitHub access" })).toHaveAttribute(
      "href",
      "/admin/github-access",
    );
    expect(screen.queryByRole("button", { name: "Switch owner" })).not.toBeInTheDocument();
  });

  it("shows Switch owner on Repositories when multiple owners are manageable", async () => {
    const user = userEvent.setup();
    const ownerLogin = tracked.owner.login;
    api.mockImplementation((path: string) => {
      if (String(path).includes("/system/status")) {
        return Promise.resolve({ tokenState: "OK", rateLimitReset: null });
      }
      if (String(path).includes("/api/v1/me/admin-owners")) {
        return Promise.resolve([
          { id: 1, login: ownerLogin, type: "USER", canManageGitHubAccess: true },
          { id: 2, login: "orbit", type: "USER", canManageGitHubAccess: true },
        ]);
      }
      return Promise.resolve([tracked, privateRepo]);
    });
    render(
      <MemoryRouter initialEntries={[`/admin/owners/${ownerLogin}/repositories`]}>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/admin/owners/:owner/repositories" element={<RepositoriesPage />} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("button", { name: "Switch owner" })).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Switch owner" }));
    expect(screen.getByText("Switch owner")).toBeInTheDocument();
    expect(screen.getByRole("option", { name: /orbit/i })).toBeInTheDocument();
    await user.click(screen.getByRole("option", { name: /orbit/i }));
    expect(await screen.findByRole("heading", { name: "orbit repositories" })).toBeInTheDocument();
  });

  it("polls collection requests after Refresh from GitHub accepts work", async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    let pollCount = 0;
    api.mockImplementation((path: string, init?: RequestInit) => {
      const url = String(path);
      if (url.includes("/system/status")) {
        return Promise.resolve({ tokenState: "OK", rateLimitReset: null });
      }
      if (url.endsWith("/admin/repositories/refresh") && init?.method === "POST") {
        return Promise.resolve([{ requestId: "req-1" }, { requestId: "" }]);
      }
      if (url.includes("/collection-requests/req-1")) {
        pollCount += 1;
        return Promise.resolve({ state: pollCount === 1 ? "ACTIVE" : "FAILED" });
      }
      if (url.includes("/admin/repositories")) {
        return Promise.resolve([tracked]);
      }
      return Promise.resolve([]);
    });
    renderRepos();
    expect(await screen.findByText(tracked.fullName)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Refresh from GitHub" }));
    expect(await screen.findByRole("status")).toHaveTextContent(/Refreshing repositories/);
    await vi.advanceTimersByTimeAsync(1100);
    expect(await screen.findByRole("status")).toHaveTextContent(/Refreshing repositories/);
    await vi.advanceTimersByTimeAsync(5000);
    expect(await screen.findByText(/Repository refresh did not complete/)).toBeInTheDocument();
    expect(screen.queryByRole("status")).not.toBeInTheDocument();
    vi.useRealTimers();
  });

  it("clears a pending refresh when polling throws", async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    api.mockImplementation((path: string, init?: RequestInit) => {
      const url = String(path);
      if (url.includes("/system/status")) {
        return Promise.resolve({ tokenState: "OK", rateLimitReset: null });
      }
      if (url.endsWith("/admin/repositories/refresh") && init?.method === "POST") {
        return Promise.resolve([{ requestId: "req-err" }]);
      }
      if (url.includes("/collection-requests/req-err")) {
        return Promise.reject(new Error("poll failed"));
      }
      if (url.includes("/admin/repositories")) {
        return Promise.resolve([tracked]);
      }
      return Promise.resolve([]);
    });
    renderRepos();
    expect(await screen.findByText(tracked.fullName)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Refresh from GitHub" }));
    expect(await screen.findByRole("status")).toHaveTextContent(/Refreshing repositories/);
    await vi.advanceTimersByTimeAsync(1100);
    expect(await screen.findByText("poll failed")).toBeInTheDocument();
    expect(screen.queryByRole("status")).not.toBeInTheDocument();
    vi.useRealTimers();
  });

  it("treats empty admin-owners as no owner switcher", async () => {
    const ownerLogin = tracked.owner.login;
    api.mockImplementation((path: string) => {
      if (String(path).includes("/system/status")) {
        return Promise.resolve({ tokenState: "OK", rateLimitReset: null });
      }
      if (String(path).includes("/api/v1/me/admin-owners")) {
        return Promise.reject(new Error("owners down"));
      }
      return Promise.resolve([tracked]);
    });
    render(
      <MemoryRouter initialEntries={[`/admin/owners/${ownerLogin}/repositories`]}>
        <Routes>
          <Route path="/admin/owners/:owner/repositories" element={<RepositoriesPage />} />
        </Routes>
      </MemoryRouter>,
    );
    expect(
      await screen.findByRole("heading", { name: `${ownerLogin} repositories` }),
    ).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Switch owner" })).not.toBeInTheDocument();
  });
});
