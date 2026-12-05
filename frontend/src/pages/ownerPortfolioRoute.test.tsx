import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import { anonymousMe } from "../lib/auth";
import { TOKEN_MISSING } from "../lib/githubAccess";
import { dashboardReady, repository } from "../test/fixtures";

const { api, loadMe } = vi.hoisted(() => ({ api: vi.fn(), loadMe: vi.fn() }));
vi.mock("../lib/api", async (original) => ({
  ...(await original<typeof import("../lib/api")>()),
  api,
}));
vi.mock("../lib/auth", async (original) => ({
  ...(await original<typeof import("../lib/auth")>()),
  loadMe,
}));
vi.mock("echarts-for-react", () => ({
  default: ({ option }: { option: { series?: { name?: string }[] } }) => (
    <div
      data-testid="echart-warning"
      data-warning={option.series?.some((series) => series.name === "Collection warning")}
    />
  ),
}));

import App from "../App";

const admin = {
  ...anonymousMe,
  authenticated: true,
  userId: "1",
  displayName: "Mock Admin",
  roles: ["USER", "ADMIN"],
  actions: ["MUTATE"],
};

const ownerDashboard = {
  ...dashboardReady,
  repositories: [
    {
      ...dashboardReady.repositories[0],
      discoverabilityPassed: 12,
      discoverabilityTotal: 13,
      activityStatus: "ACTIVE",
      activityAt: "2026-09-23T00:00:00Z",
    },
  ],
};

describe("owner portfolio route", () => {
  it("uses the account Repositories selection for counts and POST targets, not the home union", async () => {
    sessionStorage.clear();
    api.mockClear();
    const user = userEvent.setup();
    const makeRepo = (id: number, login: string, name: string) => ({
      ...repository,
      id,
      name,
      fullName: `${login}/${name}`,
      owner: { ...repository.owner, login },
    });
    const repos = [
      makeRepo(11, "northstar", "audit-ledger"),
      makeRepo(12, "northstar", "core"),
      makeRepo(21, "quasar", "tools"),
      makeRepo(31, "atlas-13", "core"),
    ];
    const recorded: number[] = [];
    let activeId: number | null = null;
    const planner = { timezone: "Europe/Moscow", from: "06:00", to: "18:00", open: false };
    loadMe.mockResolvedValue({ ...admin, ownerLogin: "northstar" });
    api.mockImplementation((path: string, init?: RequestInit) => {
      const { pathname, searchParams } = new URL(path, "http://localhost");
      if (pathname === "/api/v1/me/admin-owners") {
        return Promise.resolve([
          { id: 1, login: "northstar", type: "User", canManageGitHubAccess: true },
          { id: 2, login: "quasar", type: "User", canManageGitHubAccess: true },
        ]);
      }
      if (pathname === "/api/v1/admin/system/status") {
        return Promise.resolve({ tokenState: "OK", planner });
      }
      if (pathname === "/api/v1/collection-status") {
        return Promise.resolve({
          lastSyncAt: "2026-12-04T17:57:00Z",
          repositories: repos
            .filter((repo) => repo.trackingEnabled)
            .map(({ id, fullName }) => ({
              id,
              fullName,
              collectionStatus: id === activeId ? "RUNNING" : null,
              jobs: [],
            })),
        });
      }
      if (pathname === "/api/v1/admin/repositories") return Promise.resolve(repos.slice());
      if (pathname === "/api/v1/admin/repositories/12/tracking" && init?.method === "POST") {
        repos[1] = { ...repos[1], trackingEnabled: false };
        return Promise.resolve(repos[1]);
      }
      const publicationMatch = pathname.match(
        /^\/api\/v1\/admin\/repositories\/(\d+)\/publication(?:\/impact)?$/,
      );
      if (publicationMatch) {
        const repositoryId = Number(publicationMatch[1]);
        const policy = {
          dashboard: true,
          traffic: true,
          stats: true,
          search: true,
          topics: true,
          growthEvents: true,
        };
        if (pathname.endsWith("/impact")) {
          return Promise.resolve({
            proposed: policy,
            revision: 1,
            affectedBadges: [],
            fingerprint: "ok",
          });
        }
        return Promise.resolve({
          repositoryId,
          ownerId: 1,
          canonicalPath: `/${repos.find((repo) => repo.id === repositoryId)?.fullName ?? "repo"}`,
          revision: 1,
          configured: policy,
          effective: policy,
          visibility: "PUBLIC",
          visibilityVerifiedAt: "2026-12-05T00:00:00Z",
          publishable: true,
          blockReasons: [],
          allowedActions: ["PREVIEW_IMPACT", "UPDATE"],
        });
      }
      const collection = pathname.match(/^\/api\/v1\/repositories\/(\d+)\/collections$/);
      if (collection && init?.method === "POST") {
        expect(new Headers(init.headers).get("Idempotency-Key")).toBeTruthy();
        recorded.push(Number(collection[1]));
        return Promise.resolve({});
      }
      if (pathname === "/api/v1/owners") {
        const login = searchParams.get("login");
        return Promise.resolve({
          items: login ? [{ ownerId: "1", login }] : [],
          nextCursor: null,
        });
      }
      if (pathname === "/api/v1/owners/1/repositories") {
        return Promise.resolve({ items: [{ repositoryId: "11", name: "audit-ledger" }] });
      }
      if (pathname === "/api/v1/repositories/11") return Promise.resolve(repos[0]);
      if (pathname.endsWith("/traffic/kpi")) {
        const zero = { value: 0 };
        return Promise.resolve({
          metrics: { views: zero, visitors: zero, clones: zero, uniqueCloners: zero },
        });
      }
      return Promise.resolve([]);
    });
    render(
      <MemoryRouter initialEntries={["/?sort=stars&order=desc&limit=25"]}>
        <App />
      </MemoryRouter>,
    );
    const openAccount = async () =>
      user.click(await screen.findByRole("button", { name: "Account menu" }));
    const collect = async (label: string, ids: number[]) => {
      recorded.length = 0;
      const item = await screen.findByRole("menuitem", { name: label });
      await waitFor(() => expect(item).toBeEnabled());
      await user.click(item);
      await waitFor(() => expect(recorded).toEqual(ids));
    };
    const footer = within(await screen.findByRole("contentinfo"));
    const about = footer.getByRole("button", { name: "About data" });
    const explanation = /Data is collected once per day\. Referrers and paths/;
    const schedule = /Auto-collect runs every day from 06:00 to 18:00 Europe\/Moscow/;
    expect(await footer.findByText(/Last sync: Dec 4/)).toBeVisible();
    expect(await footer.findByText(/Outside auto-collect window/)).toBeVisible();
    expect(footer.getByRole("link", { name: "GitHub" })).toHaveAttribute(
      "href",
      "https://github.com/KHolodilin/repo-growth-monitor",
    );
    expect(about).toHaveAttribute("aria-expanded", "false");
    expect(footer.queryByText(explanation)).not.toBeInTheDocument();
    expect(footer.queryByText(schedule)).not.toBeInTheDocument();

    await openAccount();
    await collect("Collect 3 repositories", [11, 12, 21]);
    await openAccount();
    await user.click(screen.getByRole("menuitem", { name: "Repositories" }));
    expect(await screen.findByRole("heading", { name: "northstar repositories" })).toBeVisible();
    expect(footer.getByText(/Last sync: Dec 4/)).toBeVisible();
    expect(footer.getByText(/Outside auto-collect window/)).toBeVisible();
    expect(footer.queryByRole("link", { name: "GitHub" })).not.toBeInTheDocument();
    await user.click(about);
    expect(about).toHaveAttribute("aria-expanded", "true");
    expect(footer.getByText(explanation)).toBeVisible();
    expect(footer.getByText(schedule)).toBeVisible();
    await user.type(screen.getByRole("textbox", { name: "Search repositories" }), "ledger");
    expect(screen.queryByRole("link", { name: "core" })).not.toBeInTheDocument();
    await openAccount();
    await collect("Collect 2 repositories", [11, 12]);
    await user.clear(screen.getByRole("textbox", { name: "Search repositories" }));
    // Account-level status, unlike the request, still observes a run for a different owner.
    activeId = 21;
    await user.click(screen.getByRole("link", { name: "audit-ledger" }));
    expect(await footer.findByText(/Collecting…/)).toBeVisible();
    await openAccount();
    await collect("Collect this repository", [11]);
    activeId = null;
    await openAccount();
    await user.click(screen.getByRole("menuitem", { name: "Repositories" }));
    expect(await screen.findByRole("heading", { name: "northstar repositories" })).toBeVisible();
    const confirm = vi.spyOn(window, "confirm").mockReturnValueOnce(true);
    const coreLink = screen.getByRole("link", { name: "core" });
    const coreRow = coreLink.closest("div.grid") ?? coreLink.parentElement?.parentElement;
    await user.click(within(coreRow as HTMLElement).getByRole("button", { name: "Publication" }));
    const corePanel = screen.getByRole("region", { name: "core publication settings" });
    await user.click(within(corePanel).getByRole("checkbox", { name: "Track repository" }));
    await user.click(within(corePanel).getByRole("button", { name: "Save" }));
    confirm.mockRestore();
    await openAccount();
    await collect("Collect 1 repository", [11]);
    await user.click(screen.getByRole("button", { name: "Switch owner" }));
    await user.click(await screen.findByRole("option", { name: "quasar" }));
    expect(await screen.findByRole("heading", { name: "quasar repositories" })).toBeVisible();
    expect(footer.getByText(/Last sync: Dec 4/)).toBeVisible();
    expect(await footer.findByText(/Outside auto-collect window/)).toBeVisible();
    expect(footer.getByText(schedule)).toBeVisible();
    await user.click(about);
    expect(about).toHaveAttribute("aria-expanded", "false");
    expect(footer.queryByText(explanation)).not.toBeInTheDocument();
    expect(footer.queryByText(schedule)).not.toBeInTheDocument();
    expect(api.mock.calls.filter(([path]) => path === "/api/v1/me/admin-owners")).toHaveLength(1);
    await openAccount();
    await collect("Collect 1 repository", [21]);
  });

  it.each([
    ["atlas-13", false],
    ["atlas-18", false],
    ["quasar", true],
  ])("scopes collection warnings on the signed-in %s owner route", async (owner, assigned) => {
    const user = userEvent.setup();
    loadMe.mockResolvedValue(admin);
    const observed = new Date();
    observed.setUTCDate(observed.getUTCDate() - 2);
    api.mockImplementation((path: string) => {
      if (path === "/api/v1/me/admin-owners") {
        return Promise.resolve([
          { id: 2, login: "quasar", type: "User", canManageGitHubAccess: true },
        ]);
      }
      if (path === "/api/v1/collection-status") {
        return Promise.resolve({
          lastSyncAt: ownerDashboard.lastSyncAt,
          repositories: [{ ...ownerDashboard.repositories[0], fullName: "quasar/core" }],
        });
      }
      if (path === "/api/v1/admin/system/status") {
        return Promise.resolve({
          tokenState: assigned ? "OK" : "MISSING",
          planner: { timezone: "Europe/Moscow", from: "06:00", to: "18:00", open: false },
        });
      }
      if (path.includes("/api/v1/dashboard?")) {
        return Promise.resolve({
          ...ownerDashboard,
          traffic: [
            {
              date: observed.toISOString().slice(0, 10),
              views: 10,
              visitors: 5,
              clones: 1,
              uniqueCloners: 1,
            },
          ],
          repositories: ownerDashboard.repositories.map((repo) => ({
            ...repo,
            fullName: `${owner}/core`,
            collectionStatus: assigned ? "PARTIAL" : null,
            jobs: assigned ? repo.jobs : [],
          })),
        });
      }
      return Promise.resolve({});
    });
    render(
      <MemoryRouter initialEntries={[`/${owner}?period=7d`]}>
        <App />
      </MemoryRouter>,
    );
    await waitFor(() =>
      expect(screen.getByTestId("echart-warning")).toHaveAttribute(
        "data-warning",
        String(assigned),
      ),
    );
    expect(Boolean(screen.queryByRole("button", { name: "⚠ 1 repository" }))).toBe(assigned);
    expect(screen.getByRole("link", { name: "core" })).toBeVisible();
    await user.click(screen.getByRole("button", { name: "Account menu" }));
    expect(screen.getByText("Mock Admin")).toBeVisible();
    if (assigned) {
      expect(await screen.findByRole("menuitem", { name: "Collect 1 repository" })).toBeEnabled();
    } else {
      expect(
        screen.queryByRole("menuitem", { name: /collect|select repositories first/i }),
      ).not.toBeInTheDocument();
      expect(screen.queryByText("No GitHub token")).not.toBeInTheDocument();
      expect(screen.queryByText(TOKEN_MISSING)).not.toBeInTheDocument();
      const footer = within(screen.getByRole("contentinfo"));
      await user.click(footer.getByRole("button", { name: "About data" }));
      expect(footer.getByText(/Data is collected once per day/)).toBeVisible();
      expect(
        footer.queryByText(
          /Last sync|No successful sync yet|Outside auto-collect|Auto-collect runs/,
        ),
      ).not.toBeInTheDocument();
    }
  });

  it("does not render collection controls or the empty collection warning on a foreign repo", async () => {
    const user = userEvent.setup();
    loadMe.mockResolvedValue(admin);
    api.mockImplementation((path: string) => {
      if (path === "/api/v1/me/admin-owners") {
        return Promise.resolve([
          { id: 2, login: "quasar", type: "User", canManageGitHubAccess: true },
        ]);
      }
      if (path === "/api/v1/collection-status") {
        return Promise.resolve({ lastSyncAt: ownerDashboard.lastSyncAt, repositories: [] });
      }
      if (path === "/api/v1/admin/system/status") {
        return Promise.resolve({
          tokenState: "OK",
          planner: { timezone: "Europe/Moscow", from: "06:00", to: "18:00", open: false },
        });
      }
      if (path.startsWith("/api/v1/owners?")) {
        return Promise.resolve({
          items: [{ ownerId: "18", login: "atlas-18" }],
          nextCursor: null,
        });
      }
      if (path.startsWith("/api/v1/owners/18/repositories")) {
        return Promise.resolve({
          items: [{ repositoryId: "13", name: "core", fullName: "atlas-18/core" }],
          nextCursor: null,
        });
      }
      if (path === "/api/v1/repositories/13") {
        return Promise.resolve({
          ...repository,
          name: "core",
          fullName: "atlas-18/core",
          owner: { ...repository.owner, login: "atlas-18" },
        });
      }
      if (path.includes("/traffic/kpi")) {
        const zero = { value: 0 };
        return Promise.resolve({
          metrics: { views: zero, visitors: zero, clones: zero, uniqueCloners: zero },
        });
      }
      return Promise.resolve([]);
    });
    render(
      <MemoryRouter initialEntries={["/atlas-18/core?tab=overview"]}>
        <App />
      </MemoryRouter>,
    );
    expect(await screen.findByText("About this repository")).toBeVisible();
    expect(screen.queryByText("No collection data yet.")).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Account menu" }));
    expect(screen.getByText("Mock Admin")).toBeVisible();
    expect(
      screen.queryByRole("menuitem", { name: /collect|select repositories first/i }),
    ).not.toBeInTheDocument();
    const footer = within(screen.getByRole("contentinfo"));
    await user.click(footer.getByRole("button", { name: "About data" }));
    expect(footer.getByText(/Data is collected once per day/)).toBeVisible();
    expect(
      footer.queryByText(/Last sync|No successful sync yet|Outside auto-collect|Auto-collect runs/),
    ).not.toBeInTheDocument();
  });

  it("shows Disc. and Activity for admin like main Portfolio", async () => {
    loadMe.mockResolvedValue(admin);
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (url.includes("/system/status")) {
        return Promise.resolve({
          tokenState: "OK",
          rateLimitReset: null,
          planner: { timezone: "UTC", from: "06:00", to: "18:00", open: false },
        });
      }
      return Promise.resolve(ownerDashboard);
    });
    render(
      <MemoryRouter initialEntries={["/KHolodilin"]}>
        <App />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("columnheader", { name: "Disc." })).toBeInTheDocument();
    expect(screen.getByRole("columnheader", { name: "Activity" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Disc\./ })).toBeInTheDocument();
    expect(screen.getByText("12")).toBeInTheDocument();
    const crumb = screen.getByRole("navigation", { name: "Breadcrumb" });
    expect(crumb).toHaveTextContent(/Home/);
    expect(crumb).toHaveTextContent("KHolodilin");
    expect(screen.getByRole("link", { name: "Home" })).toHaveAttribute("href", "/");
    expect(screen.getByRole("heading", { name: "KHolodilin" })).toBeInTheDocument();
    const controls = screen.getByTestId("portfolio-controls");
    expect(controls.parentElement?.className).toContain("md:flex");
    expect(controls.parentElement?.className).toContain("md:flex-nowrap");
    expect(controls.className).toContain("shrink-0");
    expect(
      screen.getByRole("link", { name: ownerDashboard.repositories[0].fullName.split("/")[1] }),
    ).toBeInTheDocument();
    expect(
      screen.queryByRole("link", { name: ownerDashboard.repositories[0].fullName }),
    ).not.toBeInTheDocument();
    expect(
      api.mock.calls.some(
        ([path]) =>
          (String(path).includes("/api/v1/dashboard?") ||
            String(path).includes("/api/v1/collection-status?")) &&
          String(path).includes("owner=KHolodilin"),
      ),
    ).toBe(true);
  });

  it("shows Disc. and Activity on the public owner dashboard for anonymous", async () => {
    loadMe.mockResolvedValue(anonymousMe);
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (url.startsWith("/api/v1/owners?login=")) {
        return Promise.resolve({
          items: [{ ownerId: "1", login: "KHolodilin" }],
          nextCursor: null,
        });
      }
      if (url === "/api/v1/owners/1") {
        return Promise.resolve({
          ownerId: "1",
          login: "KHolodilin",
          ownerType: "USER",
        });
      }
      if (url.includes("/api/v1/dashboard?")) {
        return Promise.resolve(ownerDashboard);
      }
      if (url.includes("/growth-events")) {
        return Promise.resolve([]);
      }
      return Promise.resolve({});
    });
    render(
      <MemoryRouter initialEntries={["/KHolodilin"]}>
        <App />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("columnheader", { name: "Disc." })).toBeInTheDocument();
    expect(screen.getByRole("columnheader", { name: "Activity" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Disc\./ })).toBeInTheDocument();
    expect(screen.getByText("12")).toBeInTheDocument();
    expect(
      screen.getByRole("link", { name: ownerDashboard.repositories[0].fullName.split("/")[1] }),
    ).toBeInTheDocument();
    expect(
      screen.queryByRole("link", { name: ownerDashboard.repositories[0].fullName }),
    ).not.toBeInTheDocument();
  });

  it("keeps admin home on the owners directory, not unfiltered Portfolio", async () => {
    localStorage.clear();
    loadMe.mockResolvedValue(admin);
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (url.startsWith("/api/v1/owners?")) {
        return Promise.resolve({
          items: [
            {
              ownerId: "1",
              login: "northstar",
              canonicalPath: "/northstar",
              repositories: 9,
              stars: 100,
              forks: 10,
              watchers: 5,
              contributors: 3,
              complete: true,
              contributorsComplete: true,
            },
          ],
          nextCursor: null,
        });
      }
      if (url.includes("/system/status") || url.includes("/collection-status")) {
        return Promise.resolve({
          tokenState: "OK",
          rateLimitReset: null,
          lastSyncAt: null,
          repositories: [],
          planner: { timezone: "UTC", from: "06:00", to: "18:00", open: false },
        });
      }
      return Promise.resolve({});
    });
    render(
      <MemoryRouter initialEntries={["/?sort=stars&order=desc&limit=25"]}>
        <App />
      </MemoryRouter>,
    );
    expect(
      await screen.findByRole("heading", {
        name: /Understand how your open source projects grow/i,
      }),
    ).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Owners" })).toBeInTheDocument();
    expect(await screen.findByRole("link", { name: "northstar" })).toHaveAttribute(
      "href",
      "/northstar",
    );
    expect(screen.queryByRole("heading", { name: "Portfolio" })).not.toBeInTheDocument();
    expect(api.mock.calls.some(([path]) => String(path).startsWith("/api/v1/owners?"))).toBe(true);
    expect(
      api.mock.calls.some(
        ([path]) => String(path).includes("/api/v1/dashboard?") && !String(path).includes("owner="),
      ),
    ).toBe(false);
  });
});
