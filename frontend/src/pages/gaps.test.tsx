import { render, screen, within, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  adminOwnersFixture,
  dashboardReady,
  repository,
  searchResults,
  snapshotHistory,
  topicResults,
  traffic,
} from "../test/fixtures";
import { respondTrafficResources } from "../test/trafficResources";
import { GrowthEventSettingsCard } from "../components/GrowthEventSettingsCard";
import { Layout } from "../components/Layout";
import { PersistentECharts } from "../components/PersistentECharts";
import { SearchResultsTable } from "../components/SearchResultsTable";
import { SnapshotHistoryView as SnapshotHistoryChart } from "../components/SnapshotHistoryView";
import { TopicResultsTable } from "../components/TopicResultsTable";
import { DashboardPage } from "./DashboardPage";
import { QueryDetailsPage } from "./QueryDetailsPage";
import { SearchResultsPage } from "./SearchResultsPage";
import { TopicDetailsPage } from "./TopicDetailsPage";
import { TrafficHistoryPage } from "./TrafficHistoryPage";
import { RepositoryDetailsPage } from "./RepositoryDetailsPage";
import { respondKpi } from "../test/kpiFixtures";

const { api } = vi.hoisted(() => ({ api: vi.fn() }));
vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/api")>();
  return { ...actual, api };
});

describe("coverage gaps", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  beforeEach(() => {
    api.mockReset();
    document.cookie = "topics_visibility_scope_13=; path=/; max-age=0";
    document.cookie = "topics_visibility_scope_8=; path=/; max-age=0";
  });

  it("covers dashboard first collection, all-period KPIs and failed collect", async () => {
    const user = userEvent.setup();
    api.mockImplementation((path: string) => {
      if (String(path).includes("/me/admin-owners")) {
        return Promise.resolve(adminOwnersFixture);
      }
      if (String(path).includes("/collections") || /\/collect(?:\?|$)/.test(String(path))) {
        return Promise.reject(new Error("busy"));
      }
      return Promise.resolve({
        ...dashboardReady,
        lastSyncAt: undefined,
        state: "FIRST_COLLECTION",
        activeCollection: { status: "RUNNING", successfulJobs: 0, plannedJobs: 1 },
        summary: {
          ...dashboardReady.summary,
          stars: { total: 21, change: -1 },
          views: { value: 10, growthPercent: 0 },
        },
        repositories: [
          { ...dashboardReady.repositories[0], growthPercent: null, collectionStatus: "SUCCESS" },
          {
            ...dashboardReady.repositories[0],
            id: 8,
            fullName: "KHolodilin/other",
            visitors: 1,
            growthPercent: null,
          },
        ],
      });
    });
    render(
      <MemoryRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<DashboardPage />} />
            <Route path="/admin/repositories/:id" element={<p>opened</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("heading", { name: "Collecting" })).toBeInTheDocument();
    expect(screen.queryByText(/Last sync|No successful sync yet/)).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: "GitHub" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "About data" })).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "all" }));
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    await user.click(screen.getByRole("menuitem", { name: "Collect 2 repositories" }));
    expect(await screen.findByText("busy")).toBeInTheDocument();
  });

  it("sorts dashboard columns and opens a repository", async () => {
    const user = userEvent.setup();
    api.mockResolvedValue({
      ...dashboardReady,
      summary: { ...dashboardReady.summary, stars: { total: 21, change: 0 } },
      traffic: [{ date: "2026-09-23", views: 5, visitors: 2, clones: 1 }],
      repositories: [
        dashboardReady.repositories[0],
        {
          ...dashboardReady.repositories[0],
          id: 8,
          fullName: "KHolodilin/other",
          visitors: 1,
          growthPercent: null,
        },
      ],
    });
    render(
      <MemoryRouter>
        <Routes>
          <Route path="/" element={<DashboardPage />} />
          <Route path="/:owner/:repo" element={<p>opened</p>} />
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByText("KHolodilin/other")).toBeInTheDocument();
    await user.click(within(screen.getByRole("table")).getByRole("button", { name: /Visitors/ }));
    await user.click(within(screen.getByRole("table")).getByRole("button", { name: /Views/ }));
    await user.click(within(screen.getByRole("table")).getByRole("button", { name: /Clones/ }));
    await user.click(screen.getByRole("button", { name: /Stars/ }));
    await user.click(screen.getByRole("button", { name: "Forks" }));
    await user.click(screen.getByRole("button", { name: /Disc\./ }));
    expect(screen.getAllByText("11").length).toBeGreaterThan(0);
    await user.click(screen.getByText("KHolodilin/other"));
    expect(await screen.findByText("opened")).toBeInTheDocument();
  });

  it("shows portfolio repository cards on a phone viewport", async () => {
    const user = userEvent.setup();
    const media = {
      matches: true,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
    };
    vi.stubGlobal(
      "matchMedia",
      vi.fn(() => media),
    );
    api.mockResolvedValue({
      ...dashboardReady,
      repositories: [
        {
          ...dashboardReady.repositories[0],
          fullName: "KHolodilin/spring-transactional-outbox-kafka",
          collectionStatus: "PARTIAL",
          jobs: [{ jobType: "TRAFFIC", status: "FAILED", errorMessage: "rate limit" }],
        },
        {
          ...dashboardReady.repositories[0],
          id: 8,
          fullName: "KHolodilin/other",
          visitors: 1,
          growthPercent: null,
          collectionStatus: "SUCCESS",
          jobs: [],
        },
      ],
    });
    render(
      <MemoryRouter>
        <Routes>
          <Route path="/" element={<DashboardPage />} />
          <Route path="/:owner/:repo" element={<p>opened</p>} />
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByLabelText("Sort repositories by")).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.queryByRole("columnheader", { name: "Repository" })).not.toBeInTheDocument();
    });
    expect(
      screen.getByRole("link", { name: "KHolodilin/spring-transactional-outbox-kafka" }),
    ).toBeInTheDocument();
    await user.selectOptions(screen.getByLabelText("Sort repositories by"), "views");
    await user.click(screen.getByRole("button", { name: "Sort descending" }));
    expect(screen.getByRole("button", { name: "Sort ascending" })).toBeInTheDocument();
    expect(screen.getAllByRole("img", { name: /Partial collection/i }).length).toBeGreaterThan(0);
    const otherCard = screen.getByRole("link", { name: "KHolodilin/other" }).closest("li");
    expect(otherCard).toBeTruthy();
    await user.click(otherCard!.querySelector("dt")!);
    expect(await screen.findByText("opened")).toBeInTheDocument();
  });

  it("shows portfolio stats and keeps the period when the tab changes", async () => {
    const user = userEvent.setup();
    api.mockResolvedValue({
      ...dashboardReady,
      stats: {
        totals: {
          stars: { value: 21, absoluteChange: null, growthPercent: null },
          forks: { value: 16, absoluteChange: 0, growthPercent: 0 },
          watchers: { value: 0, absoluteChange: 0, growthPercent: 0 },
          contributors: { value: 4, absoluteChange: 4, growthPercent: null },
        },
        points: [
          {
            date: "2026-09-23",
            stars: 21,
            forks: 16,
            watchers: 0,
            contributors: 4,
            missingRepositories: 0,
          },
        ],
      },
    });
    render(
      <MemoryRouter>
        <DashboardPage />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("heading", { name: "Traffic" })).toBeInTheDocument();
    const controls = screen.getByTestId("portfolio-controls");
    expect(controls.className).toContain("flex-col");
    expect(controls.className).toContain("md:flex-row");
    expect(controls.className).toContain("gap-3");
    expect(controls.className).toContain("md:gap-2");
    expect(controls.className).toContain("md:justify-end");
    expect(controls.className).not.toContain("justify-between");
    expect(controls).toContainElement(screen.getByRole("group", { name: "Portfolio analytics" }));
    expect(controls).toContainElement(screen.getByLabelText("Portfolio period"));
    expect(screen.getByRole("group", { name: "Portfolio analytics" })).toContainElement(
      screen.getByRole("button", { name: "Traffic" }),
    );
    expect(screen.getByLabelText("Portfolio period")).toContainElement(
      screen.getByRole("button", { name: "7d" }),
    );
    expect(screen.getByRole("button", { name: "Traffic" }).parentElement).not.toBe(
      screen.getByRole("button", { name: "7d" }).parentElement,
    );
    expect(screen.getByLabelText("Portfolio period")).toHaveClass("overflow-x-auto");
    expect(screen.getByLabelText("Portfolio period").className).not.toContain("ml-auto");
    expect(screen.queryByText("Sum of repository counts")).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Stats" }));
    expect(screen.getByRole("heading", { name: "Stats" })).toBeInTheDocument();
    expect(screen.queryByText("Sum of repository counts")).not.toBeInTheDocument();
    expect(screen.getAllByText("— No change").length).toBeGreaterThan(0);
    expect(screen.getByText("Rank")).toBeInTheDocument();
    const stars = screen.getAllByText("Stars").find((element) => element.tagName === "DIV");
    expect(stars?.parentElement?.textContent).toContain("—");
    expect(stars?.parentElement?.textContent).not.toContain("vs prev");
    await user.click(screen.getByRole("button", { name: "30d" }));
    expect(screen.getByRole("heading", { name: "Stats" })).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Traffic" }));
    expect(screen.getByRole("heading", { name: "Traffic" })).toBeInTheDocument();
  });

  it("applies period from the owner Portfolio URL", async () => {
    api.mockResolvedValue(dashboardReady);
    render(
      <MemoryRouter initialEntries={["/?tab=stats&period=30d"]}>
        <DashboardPage />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("heading", { name: "Stats" })).toBeInTheDocument();
    await waitFor(() =>
      expect(screen.getByRole("button", { name: "30d" })).toHaveAttribute("aria-pressed", "true"),
    );
    expect(api.mock.calls.some(([url]) => String(url).includes("period=30d"))).toBe(true);
  });

  it("still draws the portfolio stats chart when there are no snapshots in the period", async () => {
    const user = userEvent.setup();
    api.mockResolvedValue({
      ...dashboardReady,
      stats: {
        ...dashboardReady.stats,
        points: [],
        totals: {
          stars: { value: null, absoluteChange: null, growthPercent: null },
          forks: { value: null, absoluteChange: null, growthPercent: null },
          watchers: { value: null, absoluteChange: null, growthPercent: null },
          contributors: { value: null, absoluteChange: null, growthPercent: null },
        },
      },
    });
    render(
      <MemoryRouter initialEntries={["/?tab=stats"]}>
        <DashboardPage />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("heading", { name: "Stats" })).toBeInTheDocument();
    expect(screen.queryByText("No stats for this period.")).not.toBeInTheDocument();
    expect(screen.queryByText("Sum of repository counts")).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "all" }));
    expect(screen.queryByText("vs prev")).not.toBeInTheDocument();
  });

  it("sorts every results column and opens snapshot source picker", async () => {
    const user = userEvent.setup();
    render(
      <MemoryRouter>
        <SearchResultsTable
          rows={[
            searchResults.rows[0],
            {
              ...searchResults.rows[1],
              positionDelta: null,
              result: {
                ...searchResults.rows[1].result,
                activityAt: null,
                metadataUpdatedAt: "2026-09-23T06:00:00Z",
              },
            },
          ]}
          repositoryId={13}
          trackedPosition={4}
        />
        <TopicResultsTable
          rows={[
            topicResults.rows[0],
            {
              ...topicResults.rows[1],
              result: { ...topicResults.rows[1].result, language: undefined, htmlUrl: undefined },
            },
          ]}
          repositoryId={13}
        />
        <SnapshotHistoryChart
          title="Referrer Traffic (by day)"
          kind="referrers"
          history={snapshotHistory}
        />
        <SnapshotHistoryChart
          title="Path Traffic (by day)"
          kind="paths"
          history={{ ...snapshotHistory, kind: "PATHS", dates: ["2026-09-23"], rows: [] }}
        />
        <PersistentECharts chartId="plain" series={[{ key: "Views", name: "Views" }]} option={{}} />
        <PersistentECharts
          chartId="list"
          series={[{ key: "Views", name: "Views" }]}
          option={{ legend: [] }}
        />
      </MemoryRouter>,
    );
    // Unenriched watchers/contributors stay unknown; enriched rows keep numeric values.
    expect(screen.getAllByText("—").length).toBeGreaterThan(0);
    expect(screen.getByText("7")).toBeInTheDocument();
    for (const name of [
      "#",
      "Watchers",
      "Forks",
      "Contributors",
      "Activity",
      "Δ",
      "Stars",
      "Language",
    ]) {
      const buttons = screen.queryAllByRole("button", { name: new RegExp(`^${name}`) });
      if (buttons[0]) {
        await user.click(buttons[0]);
        await user.click(buttons[0]);
      }
    }
    await user.click(screen.getByRole("button", { name: /Select sources|more sources/ }));
    expect(screen.getAllByText("github.com").length).toBeGreaterThan(0);
    await user.click(screen.getAllByRole("checkbox")[0]);
    await user.click(screen.getAllByRole("button", { name: "Views" })[0]);
    expect(screen.getByText(/No paths selected/)).toBeInTheDocument();
  });

  it("covers settings errors and empty/error pages", async () => {
    const user = userEvent.setup();
    api.mockRejectedValueOnce(new Error("settings down"));
    const loadError = render(<GrowthEventSettingsCard repositoryId={13} />);
    expect(await screen.findByText("settings down")).toBeInTheDocument();
    loadError.unmount();

    api.mockResolvedValueOnce([{ repositoryId: 13, eventType: "STAR_MILESTONE", enabled: true }]);
    const { unmount } = render(<GrowthEventSettingsCard repositoryId={8} />);
    expect(await screen.findByText("Star milestones")).toBeInTheDocument();
    api.mockRejectedValueOnce(new Error("save failed"));
    await user.click(screen.getByLabelText("Star milestones"));
    expect(await screen.findByText("save failed")).toBeInTheDocument();
    unmount();

    api.mockResolvedValueOnce([{ repositoryId: 13, eventType: "STAR_MILESTONE", enabled: true }]);
    render(<GrowthEventSettingsCard repositoryId={9} />);
    expect(await screen.findByText("Star milestones")).toBeInTheDocument();
    api.mockRejectedValueOnce("nope");
    await user.click(screen.getByLabelText("Star milestones"));
    expect(await screen.findByText("Failed to update settings")).toBeInTheDocument();

    api.mockRejectedValue(new Error("gone"));
    const missing = render(
      <MemoryRouter initialEntries={["/admin/search-runs/1"]}>
        <Routes>
          <Route path="/admin/search-runs/:id" element={<SearchResultsPage />} />
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByText("gone")).toBeInTheDocument();
    missing.unmount();

    const queryError = render(
      <MemoryRouter initialEntries={["/admin/repositories/13/search-queries/5"]}>
        <Routes>
          <Route
            path="/admin/repositories/:repositoryId/search-queries/:queryId"
            element={<QueryDetailsPage />}
          />
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByText("gone")).toBeInTheDocument();
    queryError.unmount();

    const topicError = render(
      <MemoryRouter initialEntries={["/admin/repositories/13/topics/outbox"]}>
        <Routes>
          <Route
            path="/admin/repositories/:repositoryId/topics/:topic"
            element={<TopicDetailsPage />}
          />
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByText("gone")).toBeInTheDocument();
    topicError.unmount();

    const trafficError = render(
      <MemoryRouter initialEntries={["/admin/repositories/13/traffic/history"]}>
        <Routes>
          <Route path="/admin/repositories/:id/traffic/history" element={<TrafficHistoryPage />} />
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByText("gone")).toBeInTheDocument();
    trafficError.unmount();
  });

  it("covers repository details without collection and period change", async () => {
    const user = userEvent.setup();
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve({
          ...repository,
          language: "Java",
          topics: [],
          health: {
            discoverability: [],
            communityStandards: repository.health?.communityStandards ?? [],
          },
        });
      }
      const trafficBundle = respondTrafficResources(url, {
        ...traffic,
        lastCollection: undefined,
        pathSnapshotAt: undefined,
        referrerSnapshotAt: undefined,
      });
      if (trafficBundle !== undefined) {
        return Promise.resolve(trafficBundle);
      }
      if (
        url.includes("/search/kpi") ||
        url.includes("/topics/kpi") ||
        url.includes("/stats/kpi")
      ) {
        return Promise.resolve(respondKpi(url));
      }
      if (
        url.includes("visibility") ||
        url.includes("growth-events") ||
        url.includes("stats-history")
      ) {
        return Promise.resolve(
          url.includes("stats-history")
            ? {
                repositoryId: 13,
                period: "1d",
                totals: {
                  stars: { value: null, absoluteChange: null, growthPercent: null },
                  forks: { value: null, absoluteChange: null, growthPercent: null },
                  watchers: { value: null, absoluteChange: null, growthPercent: null },
                  contributors: { value: null, absoluteChange: null, growthPercent: null },
                },
                points: [],
              }
            : [],
        );
      }
      if (url.includes("growth-event-settings")) {
        return Promise.resolve([{ repositoryId: 13, eventType: "STAR_MILESTONE", enabled: true }]);
      }
      return Promise.resolve([]);
    });
    render(
      <MemoryRouter initialEntries={["/admin/repositories/13?tab=settings"]}>
        <Routes>
          <Route path="/admin/repositories/:id" element={<RepositoryDetailsPage />} />
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByText("Automatic events")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "1d" }));
    await user.click(screen.getByRole("button", { name: "Overview" }));
    expect(await screen.findByText("No collection data yet.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Collect now" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Retry" })).not.toBeInTheDocument();
    const loadsBefore = api.mock.calls.filter((call) =>
      String(call[0]).endsWith("/repositories/13"),
    ).length;
    window.dispatchEvent(new Event("repos-collected"));
    await waitFor(() => {
      const loadsAfter = api.mock.calls.filter((call) =>
        String(call[0]).endsWith("/repositories/13"),
      ).length;
      expect(loadsAfter).toBeGreaterThan(loadsBefore);
    });
    await user.click(screen.getByRole("button", { name: "Topics Visibility" }));
    expect(await screen.findByText(/No topics yet/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Java" }));
    expect(await screen.findByText(/No language-scoped topic watches yet/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Stats" }));
    expect(await screen.findByText("No stats for this period.")).toBeInTheDocument();
  });
});
