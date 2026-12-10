import { act, cleanup, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes, useLocation, useNavigate } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { growthEvent, repository, searchHistory, traffic } from "../test/fixtures";
import { respondTrafficResources } from "../test/trafficResources";
import { respondCatalogResolve } from "../test/repoRoutes";
import { RepositoryDetailsPage } from "./RepositoryDetailsPage";

const { api } = vi.hoisted(() => ({ api: vi.fn() }));
vi.mock("../lib/api", async (original) => ({
  ...(await original<typeof import("../lib/api")>()),
  api,
}));

function renderDetails(path = "/admin/repositories/13") {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/admin/repositories/:id" element={<RepositoryDetailsPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

function LocationProbe() {
  const location = useLocation();
  return <output aria-label="location">{`${location.pathname}${location.search}`}</output>;
}

function mockDetailsApi(handlers: { repository?: () => Promise<unknown> }) {
  api.mockImplementation((path: unknown) => {
    const url = String(path);
    const catalog = respondCatalogResolve(url);
    if (catalog) return Promise.resolve(catalog);
    if (url.endsWith("/repositories/13")) {
      return handlers.repository ? handlers.repository() : Promise.resolve(repository);
    }
    if (url.includes("/admin/repositories?") || url.endsWith("/admin/repositories")) {
      return Promise.resolve([repository]);
    }
    const trafficBundle = respondTrafficResources(url, traffic);
    if (trafficBundle !== undefined) return Promise.resolve(trafficBundle);
    if (url.includes("search-queries")) return Promise.resolve([searchHistory]);
    if (url.includes("topic-watches")) return Promise.resolve([]);
    if (url.includes("growth-events")) return Promise.resolve([]);
    if (url.includes("growth-event-settings")) return Promise.resolve([]);
    return Promise.resolve([]);
  });
}

afterEach(() => cleanup());
beforeEach(() => api.mockReset());

describe("RepositoryDetailsPage load races", () => {
  it("clears a previous error when a newer load succeeds", async () => {
    api.mockImplementation((path: unknown) => {
      const url = String(path);
      const catalog = respondCatalogResolve(url);
      if (catalog) return Promise.resolve(catalog);
      if (url.endsWith("/repositories/13")) {
        return Promise.reject(new Error("temporary outage"));
      }
      if (url.includes("/admin/repositories?") || url.endsWith("/admin/repositories")) {
        return Promise.resolve([repository]);
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) return Promise.resolve(trafficBundle);
      if (url.includes("search-queries")) return Promise.resolve([searchHistory]);
      if (url.includes("topic-watches")) return Promise.resolve([]);
      if (url.includes("growth-events")) return Promise.resolve([]);
      return Promise.resolve([]);
    });

    renderDetails();
    expect(await screen.findByText("temporary outage")).toBeInTheDocument();

    mockDetailsApi({});
    await act(async () => {
      window.dispatchEvent(new Event("repos-collected"));
      await Promise.resolve();
    });
    expect(await screen.findByRole("link", { name: "GitHub Traffic" })).toBeInTheDocument();
    expect(screen.queryByText("temporary outage")).not.toBeInTheDocument();
  });

  it("ignores a stale rejection after a newer request has started", async () => {
    let failStale: (reason: unknown) => void = () => undefined;
    let finishFresh: (value: unknown) => void = () => undefined;
    let repoCalls = 0;
    mockDetailsApi({
      repository: () => {
        repoCalls += 1;
        if (repoCalls === 1) {
          return new Promise((_, reject) => {
            failStale = reject;
          });
        }
        return new Promise((resolve) => {
          finishFresh = resolve;
        });
      },
    });

    renderDetails();
    await waitFor(() => expect(repoCalls).toBe(1));
    await act(async () => {
      window.dispatchEvent(new Event("repos-collected"));
      await Promise.resolve();
    });
    await waitFor(() => expect(repoCalls).toBe(2));

    failStale(new Error("stale failure"));
    await act(async () => {
      await Promise.resolve();
    });
    expect(screen.queryByText("stale failure")).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "GitHub Traffic" })).not.toBeInTheDocument();

    finishFresh(repository);
    expect(await screen.findByRole("link", { name: "GitHub Traffic" })).toBeInTheDocument();
    expect(screen.queryByText("stale failure")).not.toBeInTheDocument();
  });

  it("aborts the in-flight repos-collected request on unmount", async () => {
    const signals: AbortSignal[] = [];
    let repoCalls = 0;
    api.mockImplementation((path: unknown, init?: RequestInit) => {
      const url = String(path);
      if (init?.signal) {
        signals.push(init.signal);
      }
      const catalog = respondCatalogResolve(url);
      if (catalog) return Promise.resolve(catalog);
      if (url.endsWith("/repositories/13")) {
        repoCalls += 1;
        if (repoCalls === 1) {
          return Promise.resolve(repository);
        }
        return new Promise(() => undefined);
      }
      if (url.includes("/admin/repositories?") || url.endsWith("/admin/repositories")) {
        return Promise.resolve([repository]);
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) return Promise.resolve(trafficBundle);
      if (url.includes("search-queries")) return Promise.resolve([searchHistory]);
      if (url.includes("topic-watches")) return Promise.resolve([]);
      if (url.includes("growth-events")) return Promise.resolve([]);
      return Promise.resolve([]);
    });

    const view = renderDetails();
    expect(await screen.findByRole("link", { name: "GitHub Traffic" })).toBeInTheDocument();
    const beforeRefresh = signals.length;
    await act(async () => {
      window.dispatchEvent(new Event("repos-collected"));
      await Promise.resolve();
    });
    await waitFor(() => expect(signals.length).toBeGreaterThan(beforeRefresh));
    const refreshSignal = signals[signals.length - 1];
    expect(refreshSignal?.aborted).toBe(false);
    view.unmount();
    expect(refreshSignal?.aborted).toBe(true);
  });

  it("keeps repository traffic visible when growth events fail", async () => {
    api.mockImplementation((path: unknown) => {
      const url = String(path);
      const catalog = respondCatalogResolve(url);
      if (catalog) return Promise.resolve(catalog);
      if (url.endsWith("/repositories/13")) return Promise.resolve(repository);
      if (url.includes("/admin/repositories?") || url.endsWith("/admin/repositories")) {
        return Promise.resolve([repository]);
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) return Promise.resolve(trafficBundle);
      if (url.includes("search-queries")) return Promise.resolve([searchHistory]);
      if (url.includes("topic-watches")) return Promise.resolve([]);
      if (url.includes("growth-events") && !url.includes("settings")) {
        return Promise.reject(new Error("events offline"));
      }
      return Promise.resolve([]);
    });

    renderDetails("/admin/repositories/13?tab=growth-events");
    expect(await screen.findByText("events offline")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Try again" })).toBeInTheDocument();
    expect(screen.queryByText(/No growth events/)).not.toBeInTheDocument();

    await act(async () => {
      screen.getByRole("button", { name: "Traffic" }).click();
      await Promise.resolve();
    });
    expect(await screen.findByRole("link", { name: "GitHub Traffic" })).toBeInTheDocument();
    expect(await screen.findByText("events offline")).toBeInTheDocument();
    expect(screen.queryByText(/No growth events/)).not.toBeInTheDocument();
  });

  it("shows the empty growth-events state only after a successful empty response", async () => {
    mockDetailsApi({});
    renderDetails("/admin/repositories/13?tab=growth-events");
    expect(await screen.findByText(/No growth events in this period/)).toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
    expect(screen.queryByText(/Loading growth events/)).not.toBeInTheDocument();
  });

  it("recovers growth events after Try again clears a prior error", async () => {
    let eventCalls = 0;
    api.mockImplementation((path: unknown) => {
      const url = String(path);
      const catalog = respondCatalogResolve(url);
      if (catalog) return Promise.resolve(catalog);
      if (url.endsWith("/repositories/13")) return Promise.resolve(repository);
      if (url.includes("/admin/repositories?") || url.endsWith("/admin/repositories")) {
        return Promise.resolve([repository]);
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) return Promise.resolve(trafficBundle);
      if (url.includes("search-queries")) return Promise.resolve([searchHistory]);
      if (url.includes("topic-watches")) return Promise.resolve([]);
      if (url.includes("growth-events") && !url.includes("settings")) {
        eventCalls += 1;
        if (eventCalls === 1) {
          return Promise.reject(new Error("events offline"));
        }
        return Promise.resolve([{ ...growthEvent, title: "Recovered launch" }]);
      }
      return Promise.resolve([]);
    });

    renderDetails("/admin/repositories/13?tab=growth-events");
    expect(await screen.findByText("events offline")).toBeInTheDocument();
    await act(async () => {
      screen.getByRole("button", { name: "Try again" }).click();
      await Promise.resolve();
    });
    expect(await screen.findByText("Recovered launch")).toBeInTheDocument();
    expect(screen.queryByText("events offline")).not.toBeInTheDocument();
  });

  it("loads only published modules and redirects an old disabled-tab URL to Overview", async () => {
    api.mockImplementation((path: unknown) => {
      const url = String(path);
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve({
          ...repository,
          modules: {
            dashboard: true,
            traffic: false,
            stats: false,
            search: false,
            topics: false,
            growthEvents: false,
          },
        });
      }
      if (url.includes("/admin/repositories")) return Promise.resolve([repository]);
      return Promise.resolve([]);
    });

    render(
      <MemoryRouter initialEntries={["/admin/repositories/13?tab=stats"]}>
        <Routes>
          <Route
            path="/admin/repositories/:id"
            element={
              <>
                <LocationProbe />
                <RepositoryDetailsPage />
              </>
            }
          />
        </Routes>
      </MemoryRouter>,
    );

    await waitFor(() =>
      expect(screen.getByRole("button", { name: "Overview" })).toHaveAttribute(
        "aria-pressed",
        "true",
      ),
    );
    expect(screen.getByLabelText("location")).toHaveTextContent(
      "/admin/repositories/13?tab=overview",
    );
    expect(screen.queryByRole("button", { name: "Traffic" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Stats" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Search Visibility" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Topics Visibility" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Growth Events" })).not.toBeInTheDocument();
    const urls = api.mock.calls.map(([path]) => String(path));
    for (const disabledPath of [
      "/traffic/",
      "/traffic-history",
      "/search-queries",
      "/topic-watches",
      "/growth-events",
    ]) {
      expect(urls.some((url) => url.includes(disabledPath))).toBe(false);
    }
  });

  it("keeps Traffic visible when Search fails", async () => {
    api.mockImplementation((path: unknown) => {
      const url = String(path);
      const catalog = respondCatalogResolve(url);
      if (catalog) return Promise.resolve(catalog);
      if (url.endsWith("/repositories/13")) return Promise.resolve(repository);
      if (url.includes("/admin/repositories?") || url.endsWith("/admin/repositories")) {
        return Promise.resolve([repository]);
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) return Promise.resolve(trafficBundle);
      if (url.includes("search-queries")) {
        return Promise.reject(new Error("search offline"));
      }
      if (url.includes("topic-watches")) return Promise.resolve([]);
      if (url.includes("growth-events")) return Promise.resolve([]);
      return Promise.resolve([]);
    });

    renderDetails();
    expect(await screen.findByRole("link", { name: "GitHub Traffic" })).toBeInTheDocument();
    expect(screen.queryByText("search offline")).not.toBeInTheDocument();

    await act(async () => {
      screen.getByRole("button", { name: "Search Visibility" }).click();
      await Promise.resolve();
    });
    expect(await screen.findByText("search offline")).toBeInTheDocument();
    expect(screen.queryByText(/Add a search query/)).not.toBeInTheDocument();

    await act(async () => {
      screen.getByRole("button", { name: "Traffic" }).click();
      await Promise.resolve();
    });
    expect(await screen.findByRole("link", { name: "GitHub Traffic" })).toBeInTheDocument();
    expect(screen.getAllByText("Visitors").length).toBeGreaterThan(0);
    expect(screen.queryByText("search offline")).not.toBeInTheDocument();
  });

  it("isolates a Topics failure from Traffic and Search", async () => {
    api.mockImplementation((path: unknown) => {
      const url = String(path);
      const catalog = respondCatalogResolve(url);
      if (catalog) return Promise.resolve(catalog);
      if (url.endsWith("/repositories/13")) return Promise.resolve(repository);
      if (url.includes("/admin/repositories?") || url.endsWith("/admin/repositories")) {
        return Promise.resolve([repository]);
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) return Promise.resolve(trafficBundle);
      if (url.includes("search-queries")) return Promise.resolve([searchHistory]);
      if (url.includes("topic-watches")) {
        return Promise.reject(new Error("topics offline"));
      }
      if (url.includes("growth-events")) return Promise.resolve([]);
      return Promise.resolve([]);
    });

    renderDetails();
    expect(await screen.findByRole("link", { name: "GitHub Traffic" })).toBeInTheDocument();

    await act(async () => {
      screen.getByRole("button", { name: "Search Visibility" }).click();
      await Promise.resolve();
    });
    expect(await screen.findByRole("heading", { name: "Search Queries" })).toBeInTheDocument();
    expect(screen.getAllByText(searchHistory.query.name).length).toBeGreaterThan(0);
    expect(screen.queryByText("topics offline")).not.toBeInTheDocument();

    await act(async () => {
      screen.getByRole("button", { name: "Topics Visibility" }).click();
      await Promise.resolve();
    });
    expect(await screen.findByText("topics offline")).toBeInTheDocument();
    expect(screen.queryByText(/No topics yet/)).not.toBeInTheDocument();
  });

  it("does not refetch Search or Topics when the Traffic period changes", async () => {
    mockDetailsApi({});
    renderDetails();
    expect(await screen.findByRole("link", { name: "GitHub Traffic" })).toBeInTheDocument();

    const countMatching = (fragment: string) =>
      api.mock.calls.filter(([path]) => String(path).includes(fragment)).length;
    const searchBefore = countMatching("search-queries");
    const topicsBefore = countMatching("topic-watches");
    const trafficHistoryBefore = countMatching("traffic-history");
    expect(searchBefore).toBeGreaterThan(0);
    expect(topicsBefore).toBeGreaterThan(0);

    const nextPeriod = screen.getByRole("button", { name: "30d" });
    await act(async () => {
      nextPeriod.click();
      await Promise.resolve();
    });
    await waitFor(() =>
      expect(countMatching("traffic-history")).toBeGreaterThan(trafficHistoryBefore),
    );
    expect(countMatching("search-queries")).toBe(searchBefore);
    expect(countMatching("topic-watches")).toBe(topicsBefore);
  });

  it("ignores a late response from a previous repository", async () => {
    let finishStale: (value: unknown) => void = () => undefined;
    const otherRepository = {
      ...repository,
      id: 14,
      name: "other-repo",
      fullName: "KHolodilin/other-repo",
    };
    function GoToOther() {
      const navigate = useNavigate();
      return (
        <button
          type="button"
          onClick={() => {
            void navigate("/admin/repositories/14");
          }}
        >
          go-14
        </button>
      );
    }
    api.mockImplementation((path: unknown) => {
      const url = String(path);
      const catalog = respondCatalogResolve(url);
      if (catalog) return Promise.resolve(catalog);
      if (url.endsWith("/repositories/13")) {
        return new Promise((resolve) => {
          finishStale = resolve;
        });
      }
      if (url.endsWith("/repositories/14")) {
        return Promise.resolve(otherRepository);
      }
      if (url.includes("/admin/repositories?") || url.endsWith("/admin/repositories")) {
        return Promise.resolve([repository, otherRepository]);
      }
      const trafficBundle = respondTrafficResources(url, {
        ...traffic,
        repository:
          url.includes("/14/") || url.includes("/repositories/14/") ? otherRepository : repository,
      });
      if (trafficBundle !== undefined) return Promise.resolve(trafficBundle);
      if (url.includes("search-queries")) return Promise.resolve([searchHistory]);
      if (url.includes("topic-watches")) return Promise.resolve([]);
      if (url.includes("growth-events")) return Promise.resolve([]);
      return Promise.resolve([]);
    });

    render(
      <MemoryRouter initialEntries={["/admin/repositories/13"]}>
        <Routes>
          <Route
            path="/admin/repositories/:id"
            element={
              <>
                <GoToOther />
                <RepositoryDetailsPage />
              </>
            }
          />
        </Routes>
      </MemoryRouter>,
    );
    await waitFor(() =>
      expect(api.mock.calls.some(([path]) => String(path).endsWith("/repositories/13"))).toBe(true),
    );

    await act(async () => {
      screen.getByRole("button", { name: "go-14" }).click();
      await Promise.resolve();
    });
    expect(await screen.findByText("other-repo")).toBeInTheDocument();

    finishStale(repository);
    await act(async () => {
      await Promise.resolve();
    });
    expect(screen.getByText("other-repo")).toBeInTheDocument();
    expect(screen.queryByText("spring-transactional-outbox-kafka")).not.toBeInTheDocument();
  });
});
