import { statsChartOption } from "../lib/statsChart";
import { Layout } from "../components/Layout";
import type { ReactNode } from "react";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { RepoSwitcher } from "../components/RepoSwitcher";
import { GrowthEventsPanel } from "../components/GrowthEventsPanel";
import { RepositoryStatsPanel } from "../components/RepositoryStatsPanel";
import { AuthProvider } from "../lib/AuthContext";
import { anonymousMe } from "../lib/auth";
import {
  growthEvent,
  repository,
  searchHistory,
  searchResults,
  snapshotHistory,
  topicHistory,
  traffic,
} from "../test/fixtures";
import { respondTrafficResources } from "../test/trafficResources";
import { respondCatalogSwitcher } from "../test/repoRoutes";
import { respondKpi } from "../test/kpiFixtures";
import { QueryDetailsPage } from "./QueryDetailsPage";
import { RepositoriesPage } from "./RepositoriesPage";
import { RepositoryDetailsPage } from "./RepositoryDetailsPage";
import { SearchResultsPage } from "./SearchResultsPage";
import { TopicDetailsPage } from "./TopicDetailsPage";
import { TrafficHistoryPage } from "./TrafficHistoryPage";

const { api, loadMe } = vi.hoisted(() => ({ api: vi.fn(), loadMe: vi.fn() }));
vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/api")>();
  return { ...actual, api };
});
vi.mock("../lib/auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/auth")>();
  return { ...actual, loadMe };
});

function renderAt(path: string, ui: ReactNode) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/admin/repositories" element={ui} />
        <Route element={<Layout />}>
          <Route path="/admin/repositories/:id" element={ui} />
          <Route path="/:owner/:repository" element={ui} />
        </Route>
        <Route path="/admin/repositories/:id/traffic/history" element={ui} />
        <Route path="/:owner/:repository/traffic/history" element={ui} />
        <Route path="/admin/repositories/:repositoryId/search-queries/:queryId" element={ui} />
        <Route path="/:owner/:repository/search-queries/:queryId" element={ui} />
        <Route path="/admin/repositories/:repositoryId/topics/:topic" element={ui} />
        <Route path="/:owner/:repository/topics/:topic" element={ui} />
        <Route path="/admin/search-runs/:id" element={ui} />
      </Routes>
    </MemoryRouter>,
  );
}

function statsKpiFromHistory(history: {
  repositoryId: number;
  period: string;
  totals: Record<
    string,
    { value: number | null; absoluteChange: number | null; growthPercent: number | null }
  >;
}) {
  const metric = (total: {
    value: number | null;
    absoluteChange: number | null;
    growthPercent: number | null;
  }) => ({
    value: total.value,
    unit: "COUNT",
    dataStatus: total.value == null ? "MISSING" : "COMPLETE",
    change:
      total.absoluteChange == null && total.growthPercent == null
        ? null
        : { absolute: total.absoluteChange, percent: total.growthPercent },
    coverage: null,
    asOf: null,
  });
  return {
    scope: "REPOSITORY",
    scopeId: String(history.repositoryId),
    period: history.period,
    metrics: {
      stars: metric(history.totals.stars),
      forks: metric(history.totals.forks),
      watchers: metric(history.totals.watchers),
      contributors: metric(history.totals.contributors),
    },
  };
}

function mockStatsPanel(
  history: Parameters<typeof statsKpiFromHistory>[0] & { points: unknown[] },
) {
  api.mockImplementation((url: string) => {
    if (String(url).includes("/stats/kpi")) {
      return Promise.resolve(statsKpiFromHistory(history));
    }
    if (String(url).includes("stats-history")) {
      return Promise.resolve(history);
    }
    return Promise.resolve([]);
  });
}

describe("extra coverage", () => {
  beforeEach(() => {
    api.mockReset();
    loadMe.mockReset();
    loadMe.mockResolvedValue({
      ...anonymousMe,
      authenticated: true,
      userId: "1",
      displayName: "Mock Admin",
      roles: ["USER", "ADMIN"],
      actions: ["MUTATE"],
    });
    document.cookie = "topics_visibility_scope_13=; path=/; max-age=0";
    document.cookie = "topics_visibility_scope_8=; path=/; max-age=0";
  });

  it("covers repo switcher search keyboard and errors", async () => {
    const user = userEvent.setup();
    const switcherRepos = [
      repository,
      {
        ...repository,
        id: 8,
        name: "other",
        fullName: "KHolodilin/other",
        trackingEnabled: false,
        visibility: "PRIVATE",
      },
      { ...repository, id: 9, name: "extra", fullName: "KHolodilin/extra", trackingEnabled: true },
    ];
    api.mockImplementation((path: string) => {
      const switcher = respondCatalogSwitcher(String(path), switcherRepos);
      if (switcher) return Promise.resolve(switcher);
      return Promise.reject(new Error(`unexpected ${path}`));
    });
    const view = render(
      <MemoryRouter initialEntries={["/admin/repositories/13"]}>
        <Routes>
          <Route
            path="/admin/repositories/:id"
            element={
              <RepoSwitcher
                currentId={13}
                currentLabel="current"
                hrefFor={(repo) => `/${repo.owner.login}/${repo.name}`}
              />
            }
          />
        </Routes>
      </MemoryRouter>,
    );
    await user.click(screen.getByLabelText("Switch repository"));
    expect(await screen.findByPlaceholderText("Search repositories")).toBeInTheDocument();
    await user.click(screen.getByLabelText("Switch repository"));
    expect(screen.queryByPlaceholderText("Search repositories")).not.toBeInTheDocument();
    await user.click(screen.getByLabelText("Switch repository"));
    await user.type(screen.getByPlaceholderText("Search repositories"), "zzz");
    expect(screen.getByText("No repositories found")).toBeInTheDocument();
    await user.clear(screen.getByPlaceholderText("Search repositories"));
    await user.type(screen.getByPlaceholderText("Search repositories"), "extra");
    const search = screen.getByPlaceholderText("Search repositories");
    fireEvent.keyDown(search, { key: "ArrowDown" });
    fireEvent.keyDown(search, { key: "ArrowUp" });
    fireEvent.keyDown(search, { key: "Enter" });
    view.unmount();

    api.mockReset();
    api.mockRejectedValueOnce(new Error("switcher down"));
    render(
      <MemoryRouter>
        <RepoSwitcher
          currentId={13}
          currentLabel="current"
          hrefFor={(repo) => `/${repo.owner.login}/${repo.name}`}
        />
      </MemoryRouter>,
    );
    await user.click(screen.getByLabelText("Switch repository"));
    expect(await screen.findByText("switcher down")).toBeInTheDocument();
    fireEvent.keyDown(document, { key: "Escape" });
    fireEvent.mouseDown(document.body);
  });

  it("covers query topic and traffic history branches", async () => {
    const user = userEvent.setup();
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (url.includes("/run")) {
        return Promise.reject(new Error("run failed"));
      }
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve(repository);
      }
      if (url.includes("/topics/") && url.includes("history")) {
        return Promise.resolve({
          ...topicHistory,
          searchStatus: "SUCCESS",
          missedDates: ["2026-09-22"],
        });
      }
      if (url.includes("/topics/") && url.includes("results")) {
        return Promise.reject(new Error("no topic snapshot"));
      }
      if (url.includes("/search-queries/") && url.includes("history")) {
        return Promise.resolve({
          ...searchHistory,
          searchStatus: "SUCCESS",
          enrichmentStatus: "SUCCESS",
          missedDates: ["2026-09-22"],
        });
      }
      if (url.includes("/search-queries/") && url.includes("results")) {
        return Promise.reject(new Error("no search snapshot"));
      }
      if (url.includes("/search-runs/")) {
        return Promise.resolve({
          ...searchResults,
          run: { ...searchResults.run, enrichmentStatus: "PARTIAL" },
        });
      }
      if (
        url.includes("traffic-history") ||
        url.includes("referrer-history") ||
        url.includes("path-history")
      ) {
        return Promise.resolve(snapshotHistory);
      }
      const kpi = respondKpi(url);
      if (kpi !== undefined) {
        return Promise.resolve(kpi);
      }
      return Promise.resolve([]);
    });

    const topicView = renderAt(
      "/admin/repositories/13/topics/outbox?scope=language",
      <TopicDetailsPage />,
    );
    expect(await screen.findByRole("heading", { name: "outbox" })).toBeInTheDocument();
    expect(screen.getByText("No topic snapshot yet.")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Run now" }));
    expect(await screen.findByText("run failed")).toBeInTheDocument();
    topicView.unmount();

    const queryView = renderAt("/admin/repositories/13/search-queries/5", <QueryDetailsPage />);
    expect(await screen.findByText("No search snapshot yet.")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Run now" }));
    expect(await screen.findByText("run failed")).toBeInTheDocument();
    queryView.unmount();

    const runView = renderAt("/admin/search-runs/9", <SearchResultsPage />);
    expect(await screen.findByText(/Enrichment: PARTIAL/)).toBeInTheDocument();
    runView.unmount();

    const historyView = renderAt(
      "/admin/repositories/13/traffic/history?kind=paths&days=7",
      <TrafficHistoryPage />,
    );
    expect(
      await screen.findByRole("heading", { name: "Path Snapshot History" }),
    ).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Referrers" }));
    await user.click(screen.getByRole("button", { name: "1d" }));
    await user.click(screen.getByRole("button", { name: "Popular Paths" }));
    await user.click(screen.getByLabelText("Show restricted pages"));
    historyView.unmount();
  });

  it("covers repository query errors polling and empty repositories", async () => {
    const user = userEvent.setup();
    api.mockImplementation((path: string, init?: RequestInit) => {
      const url = String(path);
      if (url.includes("/collections") || /\/collect(?:\?|$)/.test(url)) {
        return Promise.reject(new Error("collect failed"));
      }
      if (
        url.includes("/search-queries") &&
        init?.method === "POST" &&
        url.endsWith("/search-queries")
      ) {
        return Promise.reject(new Error("create failed"));
      }
      if (url.includes("/search-queries/run")) {
        return Promise.reject(new Error("run all failed"));
      }
      if (url.includes("/search-queries/") && init?.method === "DELETE") {
        return Promise.reject(new Error("delete failed"));
      }
      if (url.includes("/topic-watches/run")) {
        return Promise.reject(new Error("topics failed"));
      }
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve({
          ...repository,
          githubUrl: undefined,
          defaultBranch: undefined,
          lastCommitAt: undefined,
        });
      }
      const trafficBundle = respondTrafficResources(url, {
        ...traffic,
        lastCollection: {
          ...traffic.lastCollection!,
          status: "SUCCESS",
          jobs: [
            { jobType: "TRAFFIC", status: "SUCCESS" },
            { jobType: "CUSTOM_JOB", status: "PLANNED" },
            { jobType: "GROWTH_EVENTS", status: "RUNNING" },
            {
              jobType: "REFERRERS",
              status: "FAILED",
              errorMessage: "rate",
              completedAt: "2026-09-23T06:01:00Z",
            },
          ],
        },
      });
      if (trafficBundle !== undefined) {
        return Promise.resolve(trafficBundle);
      }
      if (url.includes("search-queries")) {
        return Promise.resolve([searchHistory]);
      }
      if (url.includes("topic-watches")) {
        return Promise.resolve([topicHistory]);
      }
      if (url.includes("growth-events") && !url.includes("settings")) {
        return Promise.resolve([]);
      }
      if (url.includes("growth-event-settings")) {
        return Promise.resolve([{ repositoryId: 13, eventType: "STAR_MILESTONE", enabled: true }]);
      }
      if (url.includes("stats-history") || url.includes("/stats/kpi")) {
        return Promise.reject(new Error("stats down"));
      }
      if (url.includes("/search/kpi")) {
        const band = {
          kpi: {
            value: null,
            unit: "COUNT",
            dataStatus: "MISSING",
            change: null,
            coverage: null,
            asOf: null,
          },
          series: [],
        };
        return Promise.resolve({
          scope: "REPOSITORY",
          scopeId: "13",
          period: "7d",
          metrics: { top3: band, top10: band, top20: band },
          usage: { used: 0, limit: 50, available: 50, progress: 0 },
        });
      }
      if (url.includes("/topics/kpi")) {
        const band = {
          kpi: {
            value: null,
            unit: "COUNT",
            dataStatus: "MISSING",
            change: null,
            coverage: null,
            asOf: null,
          },
          series: [],
        };
        return Promise.resolve({
          scope: "REPOSITORY",
          scopeId: "13",
          period: "7d",
          topicScope: "all",
          metrics: { top3: band, top10: band, top20: band },
        });
      }
      return Promise.resolve([]);
    });

    const details = renderAt("/admin/repositories/13?tab=search", <RepositoryDetailsPage />);
    expect(await screen.findByPlaceholderText(/transactional outbox/)).toBeInTheDocument();
    await user.type(
      screen.getByPlaceholderText(/transactional outbox/),
      "transactional outbox language:java",
    );
    expect(
      screen.getByText("This search query is already tracked for the repository"),
    ).toBeInTheDocument();
    await user.clear(screen.getByPlaceholderText(/transactional outbox/));
    await user.type(screen.getByPlaceholderText(/transactional outbox/), "brand new query");
    await user.click(screen.getByRole("button", { name: "Add query" }));
    expect(await screen.findByText("create failed")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Stats" }));
    expect(await screen.findByText("stats down")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Overview" }));
    expect(within(screen.getByRole("main")).getByText(/successful/)).toBeInTheDocument();
    details.unmount();

    const searchErrors = renderAt("/admin/repositories/13?tab=search", <RepositoryDetailsPage />);
    expect(await screen.findByRole("button", { name: "Delete" })).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Delete" }));
    expect(await screen.findByText("delete failed")).toBeInTheDocument();
    searchErrors.unmount();

    const topicErrors = renderAt("/admin/repositories/13?tab=topics", <RepositoryDetailsPage />);
    expect(await screen.findByRole("link", { name: "outbox" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Run all" })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Account menu" }));
    await user.click(screen.getByRole("menuitem", { name: "Run all" }));
    expect(await screen.findByText("topics failed")).toBeInTheDocument();
    topicErrors.unmount();

    api.mockImplementation((path: string) => {
      if (String(path).includes("/collections") || /\/collect(?:\?|$)/.test(String(path))) {
        return Promise.reject(new Error("collect failed"));
      }
      if (String(path).endsWith("/repositories/13")) {
        return Promise.resolve(repository);
      }
      const trafficBundle = respondTrafficResources(String(path), {
        ...traffic,
        lastCollection: undefined,
      });
      if (trafficBundle !== undefined) {
        return Promise.resolve(trafficBundle);
      }
      return Promise.resolve([]);
    });
    const collectView = renderAt("/admin/repositories/13?tab=overview", <RepositoryDetailsPage />);
    expect(await screen.findByText("No collection data yet.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Collect now" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Retry" })).not.toBeInTheDocument();
    collectView.unmount();

    api.mockImplementation((path: string) => {
      const url = String(path);
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve(repository);
      }
      const trafficBundle = respondTrafficResources(url, {
        ...traffic,
        lastCollection: {
          ...traffic.lastCollection!,
          status: "RUNNING",
          jobs: [{ jobType: "TRAFFIC", status: "RUNNING" }],
        },
      });
      if (trafficBundle !== undefined) {
        return Promise.resolve(trafficBundle);
      }
      if (url.includes("topic-watches")) {
        return Promise.resolve([topicHistory]);
      }
      if (url.includes("search-queries")) {
        return Promise.resolve([{ ...searchHistory, searchStatus: "READY" }]);
      }
      return Promise.resolve([]);
    });
    const running = renderAt("/admin/repositories/13?tab=overview", <RepositoryDetailsPage />);
    expect(await screen.findByText(/RUNNING/)).toBeInTheDocument();
    running.unmount();

    api.mockResolvedValue([]);
    renderAt("/admin/repositories", <RepositoriesPage />);
    expect(await screen.findByText(/No repositories yet/)).toBeInTheDocument();
  });

  it("covers growth event form save error and stats panel", async () => {
    const user = userEvent.setup();
    api.mockRejectedValueOnce(new Error("event save failed"));
    render(<GrowthEventsPanel repositoryId={13} events={[]} onChanged={vi.fn()} />);
    await user.click(screen.getByRole("button", { name: "+ Add event" }));
    await user.type(screen.getByLabelText("Title"), "Posted");
    await user.selectOptions(screen.getByLabelText("Type"), "CUSTOM");
    await user.type(screen.getByLabelText("URL"), "https://example.com");
    await user.type(screen.getByLabelText("Description"), "note");
    await user.click(screen.getByRole("button", { name: "Save" }));
    expect(await screen.findByText("event save failed")).toBeInTheDocument();

    mockStatsPanel({
      repositoryId: 13,
      period: "30d",
      totals: {
        stars: { value: 21, absoluteChange: null, growthPercent: null },
        forks: { value: 16, absoluteChange: null, growthPercent: null },
        watchers: { value: 0, absoluteChange: null, growthPercent: null },
        contributors: { value: 7, absoluteChange: null, growthPercent: null },
      },
      points: [{ date: "2026-09-23", stars: 21, forks: 16, watchers: 0, contributors: 7 }],
    });
    const stats = render(
      <MemoryRouter>
        <RepositoryStatsPanel repositoryId={13} period="30d" />
      </MemoryRouter>,
    );
    expect(await screen.findByText("View historical data")).toBeInTheDocument();
    expect(screen.queryByText("Daily totals")).not.toBeInTheDocument();
    expect(screen.getAllByText("Stars").length).toBeGreaterThan(1);
    expect(screen.getAllByText("—").length).toBeGreaterThan(0);
    expect(screen.queryByText(/vs prev/)).not.toBeInTheDocument();
    stats.unmount();
  });

  it("shows stats kpi cards from the history totals", async () => {
    mockStatsPanel({
      repositoryId: 13,
      period: "30d",
      totals: {
        stars: { value: 27, absoluteChange: 6, growthPercent: 28.6 },
        forks: { value: 19, absoluteChange: -3, growthPercent: -13.6 },
        watchers: { value: 0, absoluteChange: 0, growthPercent: 0 },
        contributors: { value: 10, absoluteChange: 2, growthPercent: 25 },
      },
      points: [
        { date: "2026-09-01", stars: 21, forks: 22, watchers: 0, contributors: 8 },
        { date: "2026-09-23", stars: 27, forks: 19, watchers: 0, contributors: 10 },
      ],
    });
    const stats = render(
      <MemoryRouter>
        <RepositoryStatsPanel repositoryId={13} period="30d" />
      </MemoryRouter>,
    );
    expect(await screen.findByText("↑ +6 (+28.6%)")).toBeInTheDocument();
    expect(screen.getByText("↓ -3 (-13.6%)")).toHaveClass("text-red-700");
    expect(screen.getByText("— No change")).toHaveClass("text-muted-foreground");
    expect(screen.getByText("↑ +2 (+25.0%)")).toBeInTheDocument();
    expect(screen.getAllByText("vs prev 30d")).toHaveLength(4);
    expect(screen.getByText("View historical data")).toBeInTheDocument();
    expect(screen.queryByText("Daily totals")).not.toBeInTheDocument();
    expect(
      [...stats.container.querySelectorAll("polyline")].map((line) => line.getAttribute("stroke")),
    ).toEqual(statsChartOption([]).series.map((line) => line.itemStyle.color));
    stats.unmount();

    mockStatsPanel({
      repositoryId: 13,
      period: "all",
      totals: {
        stars: { value: 27, absoluteChange: null, growthPercent: null },
        forks: { value: 19, absoluteChange: null, growthPercent: null },
        watchers: { value: 0, absoluteChange: null, growthPercent: null },
        contributors: { value: 10, absoluteChange: null, growthPercent: null },
      },
      points: [
        { date: "2026-09-01", stars: 21, forks: 22, watchers: 0, contributors: 8 },
        { date: "2026-09-23", stars: 27, forks: 19, watchers: 0, contributors: 10 },
      ],
    });
    const all = render(
      <MemoryRouter>
        <RepositoryStatsPanel repositoryId={13} period="all" />
      </MemoryRouter>,
    );
    expect(await screen.findByText("View historical data")).toBeInTheDocument();
    expect(screen.queryByText("Daily totals")).not.toBeInTheDocument();
    expect(screen.getAllByText("27").length).toBeGreaterThan(0);
    expect(screen.queryByText(/vs prev/)).not.toBeInTheDocument();
    expect(screen.queryByText("↑ +6 (+28.6%)")).not.toBeInTheDocument();
    expect(all.container.querySelector("polyline")).toBeNull();
  });

  it("clears stats history when the period changes on the same panel", async () => {
    const history30 = {
      repositoryId: 13,
      period: "30d",
      totals: {
        stars: { value: 27, absoluteChange: 6, growthPercent: 28.6 },
        forks: { value: 19, absoluteChange: -3, growthPercent: -13.6 },
        watchers: { value: 0, absoluteChange: 0, growthPercent: 0 },
        contributors: { value: 10, absoluteChange: 2, growthPercent: 25 },
      },
      points: [
        { date: "2026-09-01", stars: 21, forks: 22, watchers: 0, contributors: 8 },
        { date: "2026-09-23", stars: 27, forks: 19, watchers: 0, contributors: 10 },
      ],
    };
    api.mockImplementation((url: string) => {
      const history = String(url).includes("period=7d")
        ? { ...history30, period: "7d", points: [history30.points[1]] }
        : history30;
      if (String(url).includes("/stats/kpi")) {
        return Promise.resolve(statsKpiFromHistory(history));
      }
      return Promise.resolve(history);
    });
    const { rerender } = render(
      <MemoryRouter>
        <RepositoryStatsPanel repositoryId={13} period="30d" />
      </MemoryRouter>,
    );
    expect(await screen.findByText("↑ +6 (+28.6%)")).toBeInTheDocument();
    rerender(
      <MemoryRouter>
        <RepositoryStatsPanel repositoryId={13} period="7d" />
      </MemoryRouter>,
    );
    expect(await screen.findByText("View historical data")).toBeInTheDocument();
    expect(api.mock.calls.some(([url]) => String(url).includes("period=7d"))).toBe(true);
  });

  it("ignores late stats responses after unmount and surfaces load errors", async () => {
    let finish: (value: unknown) => void = () => undefined;
    api.mockImplementation(
      () =>
        new Promise((resolve) => {
          finish = resolve;
        }),
    );
    const pending = render(
      <MemoryRouter>
        <RepositoryStatsPanel repositoryId={13} period="30d" />
      </MemoryRouter>,
    );
    pending.unmount();
    const lateHistory = {
      repositoryId: 13,
      period: "30d",
      totals: {
        stars: { value: 1, absoluteChange: 0, growthPercent: 0 },
        forks: { value: 0, absoluteChange: 0, growthPercent: 0 },
        watchers: { value: 0, absoluteChange: 0, growthPercent: 0 },
        contributors: { value: 0, absoluteChange: 0, growthPercent: 0 },
      },
      points: [],
    };
    finish(lateHistory);
    await Promise.resolve();

    let fail: (reason: unknown) => void = () => undefined;
    api.mockImplementation(
      () =>
        new Promise((_, reject) => {
          fail = reject;
        }),
    );
    const lateError = render(
      <MemoryRouter>
        <RepositoryStatsPanel repositoryId={42} period="7d" />
      </MemoryRouter>,
    );
    lateError.unmount();
    fail(new Error("gone"));
    await Promise.resolve();

    api.mockRejectedValue(new Error("stats offline"));
    render(
      <MemoryRouter>
        <RepositoryStatsPanel repositoryId={13} period="30d" />
      </MemoryRouter>,
    );
    expect(await screen.findByText("stats offline")).toBeInTheDocument();
  });

  it("edits a manual growth event and sorts search topic tables", async () => {
    const user = userEvent.setup();
    const onChanged = vi.fn();
    api.mockResolvedValue({});
    render(
      <GrowthEventsPanel
        repositoryId={13}
        events={[
          growthEvent,
          { ...growthEvent, id: 2, source: "GITHUB", title: "Stars", category: "MILESTONE" },
        ]}
        onChanged={onChanged}
      />,
    );
    await user.click(screen.getByText("LinkedIn launch"));
    await user.click(screen.getAllByRole("button", { name: "Edit" })[0]);
    await user.clear(screen.getByLabelText("Title"));
    await user.type(screen.getByLabelText("Title"), "Updated");
    await user.click(screen.getByRole("button", { name: "Save" }));
    await waitFor(() => expect(onChanged).toHaveBeenCalled());

    api.mockImplementation((path: string) => {
      const url = String(path);
      const kpi = respondKpi(url);
      if (kpi !== undefined) {
        return Promise.resolve(kpi);
      }
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve(repository);
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) {
        return Promise.resolve(trafficBundle);
      }
      if (url.includes("search-queries")) {
        return Promise.resolve([
          searchHistory,
          {
            ...searchHistory,
            query: { ...searchHistory.query, id: 6, name: "other", query: "other" },
          },
        ]);
      }
      if (url.includes("topic-watches")) {
        return Promise.resolve([
          topicHistory,
          { ...topicHistory, watch: { ...topicHistory.watch, id: 8, topic: "kafka" } },
        ]);
      }
      if (url.includes("growth-events")) {
        return Promise.resolve([]);
      }
      if (url.includes("growth-event-settings")) {
        return Promise.resolve([{ repositoryId: 13, eventType: "STAR_MILESTONE", enabled: true }]);
      }
      return Promise.resolve([]);
    });
    const details = renderAt("/admin/repositories/13?tab=search", <RepositoryDetailsPage />);
    expect(
      await screen.findByRole("link", { name: "transactional outbox language:java" }),
    ).toBeInTheDocument();
    for (const name of [
      "Search Query",
      "Rank",
      "Change",
      "7d",
      "30d",
      "Best",
      "Results",
      "Updated",
    ]) {
      await user.click(screen.getAllByRole("button", { name: new RegExp(`^${name}`) })[0]);
    }
    await user.click(screen.getByRole("button", { name: "Topics Visibility" }));
    expect(await screen.findByRole("link", { name: "kafka" })).toBeInTheDocument();
    for (const name of ["Topic", "Rank", "Change", "7d", "30d", "Best", "Results", "Updated"]) {
      await user.click(screen.getAllByRole("button", { name: new RegExp(`^${name}`) })[0]);
    }
    details.unmount();
  });

  it("hides + Add event for guests", async () => {
    loadMe.mockResolvedValue(anonymousMe);
    render(
      <AuthProvider>
        <GrowthEventsPanel repositoryId={13} events={[growthEvent]} onChanged={vi.fn()} />
      </AuthProvider>,
    );
    expect(await screen.findByText("Recent Growth Events")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "+ Add event" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Edit" })).not.toBeInTheDocument();
  });
});
