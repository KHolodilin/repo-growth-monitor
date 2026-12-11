import type { ReactNode } from "react";
import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { Layout } from "../components/Layout";
import App from "../App";
import {
  adminOwnersFixture,
  dashboardReady,
  growthEvent,
  repository,
  searchHistory,
  searchResults,
  snapshotHistory,
  topicHistory,
  topicResults,
  traffic,
} from "../test/fixtures";
import { respondTrafficResources } from "../test/trafficResources";
import {
  respondCatalogResolve,
  emptyCursorPage,
  isOwnersCatalog,
  respondCatalogSwitcher,
} from "../test/repoRoutes";
import { emptySearchKpi, respondKpi, statsKpiFromTotals } from "../test/kpiFixtures";
import { DashboardPage } from "./DashboardPage";
import { QueryDetailsPage } from "./QueryDetailsPage";
import { RepositoriesPage } from "./RepositoriesPage";
import { RepositoryDetailsPage } from "./RepositoryDetailsPage";
import { SearchResultsPage } from "./SearchResultsPage";
import { TopicDetailsPage } from "./TopicDetailsPage";
import { TrafficHistoryPage } from "./TrafficHistoryPage";

const { api } = vi.hoisted(() => ({ api: vi.fn() }));

vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/api")>();
  return { ...actual, api };
});

function json(data: unknown) {
  return Promise.resolve(data);
}

function renderPath(path: string, ui: ReactNode) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/" element={<div>home</div>} />
        <Route path="/admin/dashboard" element={<div>home</div>} />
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

describe("pages", () => {
  beforeEach(() => {
    api.mockReset();
    document.cookie = "search_visibility_queries_13=; path=/; max-age=0";
    document.cookie = "topics_visibility_topics_13=; path=/; max-age=0";
    document.cookie = "topics_visibility_scope_13=; path=/; max-age=0";
    document.cookie = "topics_visibility_scope_8=; path=/; max-age=0";
  });

  it("renders dashboard ready state and sorts repositories", async () => {
    const user = userEvent.setup();
    api.mockImplementation((path: string) => {
      if (String(path).includes("/me/admin-owners")) {
        return Promise.resolve(json(adminOwnersFixture));
      }
      if (
        String(path).includes("/api/v1/dashboard") ||
        String(path).includes("/api/v1/collection-status")
      ) {
        return Promise.resolve(json(dashboardReady));
      }
      if (String(path).includes("growth-events")) {
        return Promise.reject(new Error("events down"));
      }
      return Promise.resolve(json({}));
    });
    render(
      <MemoryRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<DashboardPage />} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    expect(
      await screen.findByText("KHolodilin/spring-transactional-outbox-kafka"),
    ).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Forks" })).toBeInTheDocument();
    expect(screen.getByText("16")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Speed" })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /Growth/ }));
    await user.click(screen.getByRole("button", { name: "Account menu" }));
    await user.click(await screen.findByRole("menuitem", { name: "Collect 1 repository" }));
    await waitFor(() =>
      expect(api).toHaveBeenCalledWith(
        "/api/v1/repositories/13/collections",
        expect.objectContaining({ method: "POST" }),
      ),
    );
    await user.click(screen.getByRole("button", { name: "7d" }));
  });

  it("shows empty and error dashboard states", async () => {
    api.mockImplementation((path: string) => {
      if (String(path).includes("/system/status")) {
        return Promise.resolve(
          json({
            tokenState: "MISSING",
            rateLimitReset: null,
            planner: { timezone: "UTC", from: "10:00", to: "18:00", open: false },
          }),
        );
      }
      if (
        String(path).includes("/api/v1/dashboard") ||
        String(path).includes("/api/v1/collection-status")
      ) {
        return Promise.resolve(
          json({ ...dashboardReady, state: "NO_REPOSITORIES", repositories: [], traffic: [] }),
        );
      }
      return Promise.resolve(json({}));
    });
    const { unmount } = render(
      <MemoryRouter>
        <DashboardPage />
      </MemoryRouter>,
    );
    expect(await screen.findByText("Application is running.")).toBeInTheDocument();
    expect(
      screen.getByText(
        /Read permissions: Metadata, Contents, Administration, Issues, Pull requests/,
      ),
    ).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Select repositories" })).not.toBeInTheDocument();
    unmount();
    api.mockImplementation((path: string) => {
      if (String(path).includes("/system/status")) {
        return Promise.resolve(json({ tokenState: "OK", rateLimitReset: null, planner: null }));
      }
      return Promise.reject(new Error("down"));
    });
    render(
      <MemoryRouter>
        <DashboardPage />
      </MemoryRouter>,
    );
    expect(await screen.findByText("down")).toBeInTheDocument();
  });

  it("lists repositories and toggles tracking", async () => {
    const user = userEvent.setup();
    api.mockImplementation((path: string) => {
      if (String(path).includes("/tracking")) {
        return Promise.resolve(json({ ...repository, trackingEnabled: false }));
      }
      return Promise.resolve(
        json([
          repository,
          {
            ...repository,
            id: 8,
            name: "other",
            fullName: "KHolodilin/other",
            trackingEnabled: false,
          },
        ]),
      );
    });
    renderPath("/admin/repositories", <RepositoriesPage />);
    expect(await screen.findByText(repository.fullName)).toBeInTheDocument();
    await user.click(screen.getAllByRole("checkbox")[0]);
    await user.click(screen.getByRole("button", { name: /Refresh from GitHub/ }));
    api.mockRejectedValueOnce(new Error("token"));
    await user.click(screen.getByRole("button", { name: /Refresh from GitHub/ }));
    expect(await screen.findByText("token")).toBeInTheDocument();
  });

  it("walks repository tabs, search, topics and collect", async () => {
    const user = userEvent.setup();
    api.mockImplementation((path: string, init?: RequestInit) => {
      const url = String(path);
      if (url === "/api/v1/me/admin-owners") return json(adminOwnersFixture);
      const switcher = respondCatalogSwitcher(url, [
        repository,
        {
          ...repository,
          id: 8,
          name: "other",
          fullName: "KHolodilin/other",
          visibility: "PRIVATE",
        },
      ]);
      if (switcher) return Promise.resolve(json(switcher));
      if (isOwnersCatalog(url)) return Promise.resolve(emptyCursorPage);
      const catalog = respondCatalogResolve(url);
      if (catalog) {
        return Promise.resolve(json(catalog));
      }
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve(json(repository));
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) {
        return Promise.resolve(json(trafficBundle));
      }
      if (url.includes("search-queries")) {
        return Promise.resolve(json([searchHistory]));
      }
      if (url.includes("topic-watches")) {
        const kafka = {
          ...topicHistory,
          watch: { ...topicHistory.watch, id: 8, topic: "kafka" },
          currentRank: null,
          missedDates: undefined,
        };
        return Promise.resolve(json([topicHistory, kafka]));
      }
      if (url.includes("growth-events") && !url.includes("settings") && init?.method !== "POST") {
        return Promise.resolve(json([growthEvent]));
      }
      if (url.includes("growth-event-settings")) {
        return Promise.resolve(
          json([{ repositoryId: 13, eventType: "STAR_MILESTONE", enabled: true }]),
        );
      }
      if (url.includes("/search/kpi")) {
        return Promise.resolve(json(emptySearchKpi(13, "7d", 1)));
      }
      if (url.includes("/topics/kpi")) {
        return Promise.resolve(json(respondKpi(url)));
      }
      if (url.includes("/stats/kpi") || url.includes("stats-history")) {
        const history = {
          repositoryId: 13,
          period: "30d",
          totals: {
            stars: { value: 21, absoluteChange: null, growthPercent: null },
            forks: { value: 16, absoluteChange: null, growthPercent: null },
            watchers: { value: 0, absoluteChange: null, growthPercent: null },
            contributors: { value: 7, absoluteChange: null, growthPercent: null },
          },
          points: [{ date: "2026-09-23", stars: 21, forks: 16, watchers: 0, contributors: 7 }],
        };
        return Promise.resolve(
          json(
            url.includes("/stats/kpi") ? statsKpiFromTotals(13, "30d", history.totals) : history,
          ),
        );
      }
      if (
        url.includes("/collections") ||
        /\/collect(?:\?|$)/.test(url) ||
        url.includes("/run") ||
        url.includes("search-queries")
      ) {
        return Promise.resolve(json({}));
      }
      return Promise.resolve(json([]));
    });
    renderPath("/admin/repositories/13", <RepositoryDetailsPage />);
    expect(await screen.findByRole("link", { name: "GitHub Traffic" })).toHaveAttribute(
      "href",
      "https://github.com/KHolodilin/spring-transactional-outbox-kafka/graphs/traffic",
    );
    expect(screen.getByRole("link", { name: "GitHub Traffic" }).parentElement).toHaveClass(
      "ml-auto",
    );
    // The complete compact strip is mobile-hidden, while desktop keeps the flex layout.
    const metaStrip = screen.getByRole("link", { name: "GitHub Traffic" }).parentElement
      ?.parentElement;
    expect(metaStrip).toHaveClass("hidden", "md:flex", "flex-wrap", "border-b");
    expect(metaStrip).not.toHaveClass("flex");
    expect(metaStrip).toHaveTextContent(`${repository.stars} stars`);
    expect(metaStrip).toHaveTextContent(`${repository.forks} forks`);
    expect(metaStrip).toHaveTextContent(`${repository.watchers} watchers`);
    expect(metaStrip).toHaveTextContent(`${repository.contributors} contributors`);
    expect(metaStrip).toContainElement(screen.getByRole("button", { name: "Discoverability 1/2" }));
    expect(metaStrip).toContainElement(
      screen.getByRole("button", { name: "Community Standards 1/1" }),
    );
    const crumb = screen.getByRole("navigation", { name: "Breadcrumb" });
    expect(crumb).toHaveTextContent("Home");
    expect(crumb).toHaveTextContent(repository.owner.login);
    expect(crumb).toHaveTextContent(repository.name);
    expect(crumb).toHaveTextContent("Traffic");
    expect(screen.getByRole("tooltip", { hidden: true, name: repository.description })).toHaveClass(
      "delay-300",
      "w-72",
      "whitespace-normal",
    );
    expect(screen.getByRole("button", { name: "Discoverability 1/2" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Community Standards 1/1" })).toBeInTheDocument();
    expect(screen.queryByText("1 / 2")).not.toBeInTheDocument();
    expect(await screen.findByText("↑ 25%")).toBeInTheDocument();
    expect(screen.getByText("↓ 50%")).toBeInTheDocument();
    expect(screen.getAllByText("vs prev 7d")).toHaveLength(3);
    await user.click(screen.getAllByLabelText("Switch repository")[0]);
    expect(await screen.findByPlaceholderText("Search repositories")).toBeInTheDocument();
    expect(await screen.findByText("other")).toBeInTheDocument();
    await user.click(screen.getByRole("option", { name: repository.name }));
    await user.click(await screen.findByRole("button", { name: "legend" }));
    await user.click(screen.getByRole("button", { name: "mark" }));
    expect(await screen.findByText("Growth event")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Edit" }));
    await user.click(screen.getByRole("button", { name: "mark" }));
    api.mockResolvedValueOnce({});
    await user.click(screen.getByRole("button", { name: "Delete" }));
    await user.click(screen.getAllByRole("button", { name: "Events off" })[0]);
    await user.click(screen.getByRole("menuitemradio", { name: "GitHub events" }));
    await user.click(screen.getByRole("button", { name: "GitHub events" }));
    await user.click(screen.getByRole("menuitemradio", { name: "Promotion events" }));
    await user.click(screen.getByRole("button", { name: "Discoverability 1/2" }));
    expect(screen.queryByRole("heading", { name: "Repository Health" })).not.toBeInTheDocument();
    expect(screen.getByText("Description")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Community Standards 1/1" }));
    expect(screen.getByText("README")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Overview" }));
    const about = screen.getByRole("heading", { name: "About this repository" });
    const topicsHeading = screen.getByRole("heading", { name: "Topics" });
    const overviewHeading = screen.getByRole("heading", { level: 2, name: "Overview" });
    const collection = screen.getByRole("heading", { name: "Collection Status" });
    expect(
      about.compareDocumentPosition(topicsHeading) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
    expect(
      topicsHeading.compareDocumentPosition(overviewHeading) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
    expect(
      overviewHeading.compareDocumentPosition(collection) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
    expect(overviewHeading.closest(".grid")).toBe(collection.closest(".grid"));
    expect(about.parentElement).toHaveTextContent(repository.description ?? "");
    expect(about.querySelector("svg")).not.toBeNull();
    expect(screen.getByText("kafka")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Open repository" })).toHaveAttribute(
      "target",
      "_blank",
    );
    expect(screen.getByText("Description").parentElement).toHaveClass("text-emerald-700");
    expect(screen.getByText("Topics", { selector: "span" }).parentElement).toHaveClass(
      "text-muted-foreground",
    );
    expect(collection.parentElement?.querySelector(".text-emerald-600")).not.toBeNull();
    await user.click(screen.getAllByLabelText("Switch repository")[0]);
    await user.click(await screen.findByRole("option", { name: repository.name }));
    await user.click(screen.getByRole("button", { name: "Stats" }));
    expect(await screen.findByText("View historical data")).toBeInTheDocument();
    expect(screen.queryByText("Daily totals")).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Search Visibility" }));
    const syntax = screen.getByRole("link", { name: "Search syntax tips" });
    expect(syntax).toHaveAttribute(
      "href",
      "https://docs.github.com/en/search-github/searching-on-github/searching-for-repositories",
    );
    expect(syntax).toHaveAttribute("target", "_blank");
    expect(syntax).toHaveAttribute("rel", "noreferrer");
    expect(syntax.parentElement).toHaveTextContent("Search Queries");
    expect(syntax.parentElement?.querySelector("input")).toBeNull();
    expect(screen.getByText("1 / 50")).toBeInTheDocument();
    expect(screen.getByText("49 available")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "mark-empty" }));
    expect(screen.queryByRole("heading", { name: "Growth event" })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "mark" }));
    expect(await screen.findByText("A match in time does not prove a cause.")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Edit" }));
    await user.click(screen.getByRole("button", { name: "mark" }));
    const dialog = screen.getByRole("heading", { name: "Growth event" }).closest(".fixed");
    api.mockResolvedValueOnce({});
    await user.click(within(dialog as HTMLElement).getByRole("button", { name: "Delete" }));
    await waitFor(() =>
      expect(screen.queryByText("A match in time does not prove a cause.")).not.toBeInTheDocument(),
    );
    expect(await screen.findByRole("link", { name: searchHistory.query.name })).toBeInTheDocument();
    fireEvent.mouseEnter(screen.getByRole("link", { name: searchHistory.query.name }));
    fireEvent.mouseLeave(screen.getByRole("link", { name: searchHistory.query.name }));
    await user.click(
      screen.getByRole("checkbox", { name: `Chart line for ${searchHistory.query.name}` }),
    );
    expect(
      screen.getByText("Select search queries from the table to display rank history"),
    ).toBeInTheDocument();
    await user.click(
      screen.getByRole("checkbox", { name: `Chart line for ${searchHistory.query.name}` }),
    );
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
    await user.type(screen.getByPlaceholderText(/transactional outbox/), "new query language:java");
    await user.click(screen.getByRole("button", { name: "Add query" }));
    await user.click(screen.getAllByRole("button", { name: "Run" })[0]);
    expect(screen.queryByRole("button", { name: "Run all" })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Account menu" }));
    await user.click(screen.getByRole("menuitem", { name: "Run all" }));
    await user.click(screen.getByRole("button", { name: "Delete" }));
    await user.click(screen.getByRole("button", { name: "Topics Visibility" }));
    expect(await screen.findByText("Tracked topics")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "outbox" })).toBeInTheDocument();
    const scopeBar = screen.getByRole("button", { name: "All" }).parentElement as HTMLElement;
    expect(scopeBar).toHaveTextContent("Java");
    expect(scopeBar).not.toHaveTextContent("7d");
    expect(scopeBar.parentElement?.contains(screen.getAllByRole("button", { name: "7d" })[0])).toBe(
      true,
    );
    const outboxLine = screen.getByRole("checkbox", { name: "Chart line for outbox" });
    const topicLegend = within(
      screen.getByRole("group", { name: "13:topics:all series" }),
    ).getByRole("button", { name: "outbox" });
    await user.click(topicLegend);
    expect(outboxLine).not.toBeChecked();
    await user.click(outboxLine);
    expect(topicLegend).toHaveAttribute("aria-pressed", "true");
    await user.click(outboxLine);
    await user.click(outboxLine);
    fireEvent.mouseEnter(screen.getByRole("link", { name: "outbox" }));
    fireEvent.mouseLeave(screen.getByRole("link", { name: "outbox" }));
    await user.click(screen.getByRole("button", { name: "mark-empty" }));
    await user.click(screen.getByRole("button", { name: "mark" }));
    expect(await screen.findByText("A match in time does not prove a cause.")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Close" }));
    await user.click(screen.getByRole("button", { name: "mark" }));
    await user.click(screen.getByRole("button", { name: "Edit" }));
    await user.click(screen.getByRole("button", { name: "mark" }));
    const topicDialog = screen.getByRole("heading", { name: "Growth event" }).closest(".fixed");
    api.mockResolvedValueOnce({});
    await user.click(within(topicDialog as HTMLElement).getByRole("button", { name: "Delete" }));
    await waitFor(() =>
      expect(screen.queryByText("A match in time does not prove a cause.")).not.toBeInTheDocument(),
    );
    const topicHeader = await screen.findByRole("checkbox", { name: "Chart lines", checked: true });
    await user.click(topicHeader);
    expect(
      screen.getByText("Select topics from the table to display rank history"),
    ).toBeInTheDocument();
    await user.click(topicHeader);
    for (const name of ["Topic", "Rank", "Change", "7d", "30d", "Best", "Results", "Updated"]) {
      const buttons = screen.getAllByRole("button", { name: new RegExp(`^${name}`) });
      await user.click(buttons[buttons.length - 1]);
    }
    await user.click(screen.getByRole("button", { name: "Java" }));
    await user.click(screen.getAllByLabelText("Switch repository")[0]);
    await user.click(await screen.findByRole("option", { name: repository.name }));
    await user.click(screen.getByRole("button", { name: "All" }));
    await user.click(screen.getAllByRole("button", { name: "Run" })[0]);
    expect(screen.queryByRole("button", { name: "Run all" })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Account menu" }));
    await user.click(screen.getByRole("menuitem", { name: "Run all" }));
    await user.click(screen.getByRole("button", { name: "Growth Events" }));
    expect(await screen.findByText("Recent Growth Events")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "+ Add event" }));
    await user.type(screen.getByLabelText("Title"), "Posted");
    await user.click(screen.getByRole("button", { name: "Save" }));
  }, 20000);

  it("drops a topic event response that arrives after the period changes", async () => {
    const user = userEvent.setup();
    const pending: { resolve: (value: unknown) => void; reject: (error: Error) => void }[] = [];
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (isOwnersCatalog(url)) return Promise.resolve(emptyCursorPage);
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve(json(repository));
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) {
        return Promise.resolve(json(trafficBundle));
      }
      if (url.includes("topic-watches")) {
        return Promise.resolve(json([topicHistory]));
      }
      if (url.includes("growth-events") && !url.includes("settings")) {
        return new Promise((resolve, reject) => {
          pending.push({ resolve, reject });
        });
      }
      const kpi = respondKpi(url);
      if (kpi !== undefined) {
        return Promise.resolve(json(kpi));
      }
      return Promise.resolve(json([]));
    });
    renderPath("/admin/repositories/13?tab=topics", <RepositoryDetailsPage />);
    expect(await screen.findByText("Tracked topics")).toBeInTheDocument();
    await waitFor(() => expect(pending).toHaveLength(1));
    await user.click(screen.getAllByRole("button", { name: "30d" })[0]);
    await waitFor(() => expect(pending).toHaveLength(2));
    pending[0].resolve([]);
    await user.click(screen.getAllByRole("button", { name: "7d" })[0]);
    await waitFor(() => expect(pending).toHaveLength(3));
    pending[1].reject(new Error("late"));
    await act(() => {
      pending[2].resolve({});
      return Promise.resolve();
    });
    expect(screen.getByRole("link", { name: "outbox" })).toBeInTheDocument();
  });

  it("shows dashes when overview fields and topics were never stored", async () => {
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (isOwnersCatalog(url)) return Promise.resolve(emptyCursorPage);
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve(
          json({
            ...repository,
            topics: undefined,
            language: undefined,
            defaultBranch: undefined,
            lastCommitAt: undefined,
            githubUpdatedAt: undefined,
            githubUrl: undefined,
          }),
        );
      }
      const trafficBundle = respondTrafficResources(url, {
        ...traffic,
        lastCollection: {
          ...traffic.lastCollection!,
          status: "PARTIAL",
          completedAt: undefined,
          jobs: [{ jobType: "MYSTERY", status: "PLANNED" }],
        },
      });
      if (trafficBundle !== undefined) {
        return Promise.resolve(json(trafficBundle));
      }
      return Promise.resolve(json([]));
    });
    renderPath("/admin/repositories/13?tab=overview", <RepositoryDetailsPage />);
    expect(await screen.findByText("No topics yet.")).toBeInTheDocument();
    expect(screen.getAllByText("—").length).toBeGreaterThanOrEqual(4);
    expect(screen.getByRole("link", { name: "Open repository" })).toHaveAttribute(
      "href",
      `https://github.com/${repository.fullName}`,
    );
    expect(await screen.findByText("MYSTERY")).toBeInTheDocument();
    expect(screen.queryByText("Collection failed")).not.toBeInTheDocument();
  });

  it("shows collection failure and load error on repository page", async () => {
    const user = userEvent.setup();
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (isOwnersCatalog(url)) return Promise.resolve(emptyCursorPage);
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve(
          json({
            ...repository,
            description: "  ",
            githubUrl: undefined,
            topics: [],
            language: undefined,
            health: { discoverability: [], communityStandards: [] },
          }),
        );
      }
      const trafficBundle = respondTrafficResources(url, {
        ...traffic,
        lastCollection: {
          ...traffic.lastCollection!,
          status: "FAILED",
          jobs: [
            {
              jobType: "TRAFFIC",
              status: "FAILED",
              errorMessage: "rate limit",
              completedAt: "2026-09-23T06:01:00Z",
            },
          ],
        },
      });
      if (trafficBundle !== undefined) {
        return Promise.resolve(json(trafficBundle));
      }
      if (url.includes("visibility")) {
        return Promise.resolve(json([]));
      }
      return Promise.resolve(json([]));
    });
    renderPath("/admin/repositories/13?tab=overview", <RepositoryDetailsPage />);
    expect(await screen.findByText("Collection failed")).toBeInTheDocument();
    expect(
      screen.queryByRole("heading", { name: "About this repository" }),
    ).not.toBeInTheDocument();
    expect(screen.queryByRole("tooltip", { hidden: true })).not.toBeInTheDocument();
    expect(screen.getByText("No topics yet.")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Topics Visibility" }));
    expect(await screen.findByText(/No topics yet. Add topics/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "All" })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "1d" })).toBeInTheDocument();

    api.mockRejectedValueOnce(new Error("missing"));
    renderPath("/admin/repositories/13", <RepositoryDetailsPage />);
    expect(await screen.findByText("missing")).toBeInTheDocument();
  });

  it("covers topic query search-run and history pages plus app routes", async () => {
    const user = userEvent.setup();
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (isOwnersCatalog(url)) return Promise.resolve(emptyCursorPage);
      if (url.endsWith("/repositories/13") || url.includes("/admin/repositories?refresh")) {
        return Promise.resolve(json(url.includes("refresh") ? [repository] : repository));
      }
      if (url.includes("/api/v1/dashboard") || url.includes("/api/v1/collection-status")) {
        return Promise.resolve(json(dashboardReady));
      }
      if (url.includes("/topics/") && url.includes("history")) {
        return Promise.resolve(
          json({ ...topicHistory, missedDates: [new Date().toISOString().slice(0, 10)] }),
        );
      }
      if (url.includes("/topics/") && url.includes("results")) {
        return Promise.resolve(json(topicResults));
      }
      if (url.includes("/search-queries/") && url.includes("history")) {
        return Promise.resolve(
          json({ ...searchHistory, missedDates: [new Date().toISOString().slice(0, 10)] }),
        );
      }
      if (url.includes("/search-queries/") && url.includes("results")) {
        return Promise.resolve(json(searchResults));
      }
      if (url.includes("/search-runs/")) {
        return Promise.resolve(json(searchResults));
      }
      if (
        url.includes("traffic-history") ||
        url.includes("referrer-history") ||
        url.includes("path-history")
      ) {
        return Promise.resolve(json(snapshotHistory));
      }
      if (url.includes("/run")) {
        return Promise.resolve(json({}));
      }
      return Promise.resolve(json([]));
    });
    const topicView = renderPath("/admin/repositories/13/topics/outbox", <TopicDetailsPage />);
    expect(await screen.findByRole("heading", { name: "outbox" })).toBeInTheDocument();
    expect(screen.queryByText(/Not collected on/)).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Java" }));
    await user.click(screen.getByRole("button", { name: "Run now" }));
    topicView.unmount();

    const queryView = renderPath("/admin/repositories/13/search-queries/5", <QueryDetailsPage />);
    expect(await screen.findByText(/transactional outbox/)).toBeInTheDocument();
    expect(screen.queryByText(/Not collected on/)).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Run now" }));
    queryView.unmount();

    const runView = renderPath("/admin/search-runs/9", <SearchResultsPage />);
    expect(await screen.findByText(repository.fullName)).toBeInTheDocument();
    runView.unmount();

    const historyView = renderPath(
      "/admin/repositories/13/traffic/history?kind=paths&days=7",
      <TrafficHistoryPage />,
    );
    expect(
      await screen.findByRole("heading", { name: "Path Snapshot History" }),
    ).toBeInTheDocument();
    historyView.unmount();

    render(
      <MemoryRouter initialEntries={["/unknown/nested/not-found"]}>
        <App />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("heading", { name: "Page not found" })).toBeInTheDocument();
  });

  it("keeps the rank chart when event markers fail or arrive late", async () => {
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (isOwnersCatalog(url)) return Promise.resolve(emptyCursorPage);
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve(json(repository));
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) {
        return Promise.resolve(json(trafficBundle));
      }
      if (url.includes("search-queries")) {
        return Promise.resolve(json([searchHistory]));
      }
      if (url.includes("growth-events") && url.includes("period=all")) {
        return Promise.reject(new Error("down"));
      }
      if (url.includes("growth-events")) {
        return Promise.resolve(json([growthEvent]));
      }
      return Promise.resolve(json([]));
    });
    const rejected = renderPath("/admin/repositories/13?tab=search", <RepositoryDetailsPage />);
    expect(await screen.findByRole("link", { name: searchHistory.query.name })).toBeInTheDocument();
    rejected.unmount();

    api.mockImplementation((path: string) => {
      const url = String(path);
      if (isOwnersCatalog(url)) return Promise.resolve(emptyCursorPage);
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve(json(repository));
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) {
        return Promise.resolve(json(trafficBundle));
      }
      if (url.includes("search-queries")) {
        return Promise.resolve(json([searchHistory]));
      }
      if (url.includes("growth-events") && url.includes("period=all")) {
        return Promise.resolve(json({ nope: true }));
      }
      return Promise.resolve(json([]));
    });
    const odd = renderPath("/admin/repositories/13?tab=search", <RepositoryDetailsPage />);
    expect(await screen.findByRole("link", { name: searchHistory.query.name })).toBeInTheDocument();
    odd.unmount();

    const pending: ((value: unknown) => void)[] = [];
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (isOwnersCatalog(url)) return Promise.resolve(emptyCursorPage);
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve(json(repository));
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) {
        return Promise.resolve(json(trafficBundle));
      }
      if (url.includes("search-queries")) {
        return Promise.resolve(json([searchHistory]));
      }
      if (url.includes("growth-events") && url.includes("period=all")) {
        return new Promise((resolve) => pending.push(resolve));
      }
      return Promise.resolve(json([]));
    });
    const late = renderPath("/admin/repositories/13?tab=search", <RepositoryDetailsPage />);
    expect(await screen.findByRole("link", { name: searchHistory.query.name })).toBeInTheDocument();
    late.unmount();
    pending.forEach((resolve) => resolve([growthEvent]));
    await act(async () => {
      await Promise.resolve();
    });

    const failing: ((reason?: unknown) => void)[] = [];
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (isOwnersCatalog(url)) return Promise.resolve(emptyCursorPage);
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve(json(repository));
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) {
        return Promise.resolve(json(trafficBundle));
      }
      if (url.includes("search-queries")) {
        return Promise.resolve(json([searchHistory]));
      }
      if (url.includes("growth-events") && url.includes("period=all")) {
        return new Promise((_resolve, reject) => failing.push(reject));
      }
      return Promise.resolve(json([]));
    });
    const abandoned = renderPath("/admin/repositories/13?tab=search", <RepositoryDetailsPage />);
    expect(await screen.findByRole("link", { name: searchHistory.query.name })).toBeInTheDocument();
    abandoned.unmount();
    failing.forEach((reject) => reject(new Error("down")));
    await act(async () => {
      await Promise.resolve();
    });
  });

  it("checks all search chart lines, some of them, and none", async () => {
    const user = userEvent.setup();
    const second = {
      ...searchHistory,
      query: {
        ...searchHistory.query,
        id: 6,
        name: "kafka language:java",
        query: "kafka language:java",
      },
      currentRank: 8,
    };
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (isOwnersCatalog(url)) return Promise.resolve(emptyCursorPage);
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve(json(repository));
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) {
        return Promise.resolve(json(trafficBundle));
      }
      if (url.includes("/search/kpi")) {
        return Promise.resolve(json(emptySearchKpi(13, "7d", 2)));
      }
      if (url.includes("search-queries")) {
        return Promise.resolve(json([searchHistory, second]));
      }
      const kpi = respondKpi(url);
      if (kpi !== undefined) {
        return Promise.resolve(json(kpi));
      }
      return Promise.resolve(json([]));
    });
    document.cookie = "search_visibility_queries_13=; path=/; max-age=0";
    renderPath("/admin/repositories/13?tab=search", <RepositoryDetailsPage />);
    expect(await screen.findByText("2 / 50")).toBeInTheDocument();
    const header = await screen.findByRole("checkbox", { name: "Chart lines", checked: true });
    await user.click(header);
    expect(
      screen.getByText("Select search queries from the table to display rank history"),
    ).toBeInTheDocument();
    await user.click(screen.getByRole("checkbox", { name: "Chart line for kafka language:java" }));
    expect((header as HTMLInputElement).indeterminate).toBe(true);
    await user.click(header);
    expect(header).toBeChecked();
    expect(
      screen.getByRole("checkbox", { name: `Chart line for ${searchHistory.query.name}` }),
    ).toBeChecked();
  });
});
