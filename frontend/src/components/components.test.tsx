import { act, cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import {
  dashboardReady,
  growthEvent,
  searchResults,
  snapshotHistory,
  topicResults,
  traffic,
} from "../test/fixtures";
import { GrowthEventSettingsCard } from "./GrowthEventSettingsCard";
import { EventDetailsDialog, GrowthEventsPanel } from "./GrowthEventsPanel";
import {
  DashboardIcon,
  GitHubMarkIcon,
  LogoMark,
  RepositoriesIcon,
  SettingsIcon,
  SignInIcon,
} from "./icons";
import { Layout } from "./Layout";
import { PageBreadcrumb } from "./PageBreadcrumb";
import { PeriodSelector } from "./PeriodSelector";
import { PersistentECharts } from "./PersistentECharts";
import { ReferrerSourceIcon, referrerLineColor } from "./ReferrerSourceIcon";
import { SearchResultsTable } from "./SearchResultsTable";
import { ServicePathBadge, ServicePathToggle } from "./ServicePaths";
import { SnapshotCards } from "./SnapshotCards";
import { SnapshotHistoryView as SnapshotHistoryChart } from "./SnapshotHistoryView";
import { SnapshotHistoryTable } from "./SnapshotHistoryTable";
import { TopicResultsTable } from "./TopicResultsTable";
import { Button, Card, Skeleton } from "./ui";

const { api } = vi.hoisted(() => ({ api: vi.fn() }));
vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/api")>();
  return { ...actual, api };
});

/** Switch-owner set used by Layout Collect/banner when api mocks omit /me/admin-owners. */
const defaultAdminOwners = [
  { id: 1, login: "KHolodilin", type: "User", canManageGitHubAccess: true },
  { id: 2, login: "northstar", type: "User", canManageGitHubAccess: true },
];

function mockAdminOwners(path: string, owners = defaultAdminOwners): unknown {
  if (String(path).includes("/me/admin-owners")) {
    return owners;
  }
  return undefined;
}

function withAdminOwners(
  impl: (path: string) => unknown,
  owners = defaultAdminOwners,
): (path: string) => unknown {
  return (path: string) => {
    const listed = mockAdminOwners(path, owners);
    if (listed) {
      return Promise.resolve(listed);
    }
    return impl(path);
  };
}

function expectCollectionPost(apiMock: typeof api, repositoryId: number) {
  const call = apiMock.mock.calls.find(
    ([url]) => String(url) === `/api/v1/repositories/${repositoryId}/collections`,
  );
  expect(call).toBeDefined();
  const init = call?.[1] as RequestInit | undefined;
  expect(init?.method).toBe("POST");
  const headers = new Headers(init?.headers);
  expect(headers.get("Idempotency-Key")).toBeTruthy();
}

/** Capture Layout's 2500ms collection poll only — not Testing Library waitFor intervals. */
function mockLayoutCollectionPoll() {
  const timers: Array<() => void> = [];
  const realSetInterval = window.setInterval.bind(window);
  const realClearInterval = window.clearInterval.bind(window);
  let nextId = 1000;
  const owned = new Set<number>();
  const spy = vi.spyOn(window, "setInterval").mockImplementation((handler, delay) => {
    if (delay === 2500) {
      const id = nextId++;
      owned.add(id);
      timers.push(() => {
        if (typeof handler === "function") {
          (handler as () => void)();
        }
      });
      return id;
    }
    return realSetInterval(handler, delay);
  });
  const clear = vi.spyOn(window, "clearInterval").mockImplementation((id) => {
    if (typeof id === "number" && owned.has(id)) {
      owned.delete(id);
      return;
    }
    realClearInterval(id);
  });
  return { timers, spy, clear };
}

describe("components", () => {
  it("renders primitives icons layout and period selector", async () => {
    const user = userEvent.setup();
    const onPeriod = vi.fn();
    render(
      <MemoryRouter>
        <Layout />
        <Button>Go</Button>
        <Card>Box</Card>
        <Skeleton className="h-4" />
        <LogoMark />
        <DashboardIcon />
        <RepositoriesIcon />
        <SettingsIcon />
        <SignInIcon />
        <GitHubMarkIcon />
        <PeriodSelector period="30d" onPeriod={onPeriod} scrollable />
        <ServicePathBadge />
        <ServicePathToggle checked={false} onChange={vi.fn()} />
        <PageBreadcrumb items={[{ label: "Home", to: "/" }, { label: "Now" }]} />
      </MemoryRouter>,
    );
    expect(screen.getByText("Repo Growth")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "7d" }));
    expect(onPeriod).toHaveBeenCalledWith("7d");
  });

  it("collects from the header and reports sync failures", async () => {
    const user = userEvent.setup();
    api.mockImplementation((path: string) => {
      const owners = mockAdminOwners(path);
      if (owners) {
        return Promise.resolve(owners);
      }
      if (String(path).includes("/collections") || /\/collect(?:\?|$)/.test(String(path))) {
        return Promise.resolve({});
      }
      return Promise.resolve(dashboardReady);
    });
    const ready = render(
      <MemoryRouter initialEntries={["/KHolodilin"]}>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/:owner" element={<p>dash</p>} />
            <Route path="/admin/owners/:owner/repositories" element={<p>repos</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByText(/Last sync: Sep/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "About data" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "GitHub" })).not.toBeInTheDocument();
    expect(screen.queryByText(/collected once per day/i)).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "About data" }));
    expect(screen.getByText(/collected once per day/i)).toBeInTheDocument();
    expect(screen.queryByText(/Last updated/)).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Account menu" }));
    await user.click(screen.getByRole("menuitem", { name: "Collect 1 repository" }));
    await waitFor(() => expectCollectionPost(api, 13));
    await user.click(screen.getByRole("button", { name: "Account menu" }));
    await user.click(screen.getByRole("menuitem", { name: "Repositories" }));
    expect(screen.getByText("repos")).toBeInTheDocument();
    ready.unmount();

    let hold = true;
    const waiters: Array<(value: unknown) => void> = [];
    api.mockImplementation((path: string) => {
      const owners = mockAdminOwners(path);
      if (owners) {
        return Promise.resolve(owners);
      }
      if (String(path).includes("/collections") || /\/collect(?:\?|$)/.test(String(path))) {
        return new Promise((resolve) => {
          if (!hold) {
            resolve({});
            return;
          }
          waiters.push(resolve);
        });
      }
      return Promise.resolve(dashboardReady);
    });
    const home = render(
      <MemoryRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<p>home</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    await user.click(await screen.findByRole("menuitem", { name: "Collect 1 repository" }));
    // Progress stays on home / admin while a manual run is watched (#246).
    expect(screen.getByText("Collected 0 of 1")).toBeInTheDocument();
    home.unmount();

    const pending = render(
      <MemoryRouter initialEntries={["/KHolodilin"]}>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/:owner" element={<p>owner</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    await user.click(await screen.findByRole("menuitem", { name: "Collect 1 repository" }));
    expect(screen.getByText("Collected 0 of 1")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menuitem", { name: "Collect 1 repository" })).toBeDisabled();
    hold = false;
    waiters.forEach((resolve) => resolve({}));
    await waitFor(async () => {
      const menu = screen.queryByRole("menu");
      if (!menu) {
        await user.click(screen.getByRole("button", { name: "Account menu" }));
      }
      expect(screen.getByRole("menuitem", { name: "Collect 1 repository" })).toBeEnabled();
    });
    pending.unmount();

    api.mockImplementation(
      withAdminOwners((path: string) => {
        if (String(path).includes("/collections") || /\/collect(?:\?|$)/.test(String(path))) {
          return Promise.reject(new Error("busy"));
        }
        return Promise.resolve(dashboardReady);
      }),
    );
    const failed = render(
      <MemoryRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<p>home</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    await user.click(screen.getByRole("menuitem", { name: "Collect 1 repository" }));
    expect(await screen.findByText("busy")).toBeInTheDocument();
    failed.unmount();

    api.mockImplementation(
      withAdminOwners((path: string) => {
        if (String(path).includes("/collections") || /\/collect(?:\?|$)/.test(String(path))) {
          return Promise.reject(new Error("nope"));
        }
        return Promise.resolve({ lastSyncAt: null });
      }),
    );
    const empty = render(
      <MemoryRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<p>home</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menuitem", { name: "Select repositories first" })).toBeDisabled();
    expect(screen.getByRole("link", { name: "GitHub" })).toBeInTheDocument();
    expect(screen.queryByText(/Last sync|No successful sync yet/)).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "About data" })).toBeInTheDocument();
    empty.unmount();

    api.mockImplementation(
      withAdminOwners((path: string) => {
        if (String(path).includes("/collections") || /\/collect(?:\?|$)/.test(String(path))) {
          // eslint-disable-next-line @typescript-eslint/prefer-promise-reject-errors -- non-Error path
          return Promise.reject({ reason: "nope" });
        }
        return Promise.resolve(dashboardReady);
      }),
    );
    const plain = render(
      <MemoryRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<p>home</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    await user.click(screen.getByRole("menuitem", { name: "Collect 1 repository" }));
    expect(await screen.findByText("Collect failed")).toBeInTheDocument();
    plain.unmount();

    const rejectors: Array<(reason: Error) => void> = [];
    api.mockImplementation(
      () =>
        new Promise((_, reject) => {
          rejectors.push(reject);
        }),
    );
    const hanging = render(
      <MemoryRouter>
        <Layout />
      </MemoryRouter>,
    );
    hanging.unmount();
    await act(() => {
      rejectors.forEach((reject) => reject(new Error("late")));
      return Promise.resolve();
    });

    api.mockRejectedValue(new Error("down"));
    render(
      <MemoryRouter>
        <Layout />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("link", { name: "GitHub" })).toBeInTheDocument();
    expect(screen.queryByText(/Last sync|No successful sync yet/)).not.toBeInTheDocument();
  });

  it("collects one repository from its page and every assigned repository from home", async () => {
    const user = userEvent.setup();
    const portfolio = {
      ...dashboardReady,
      repositories: [
        dashboardReady.repositories[0],
        { ...dashboardReady.repositories[0], id: 8, fullName: "KHolodilin/other" },
      ],
    };
    api.mockImplementation(
      withAdminOwners((path: string) => {
        if (String(path).includes("/collections") || /\/collect(?:\?|$)/.test(String(path))) {
          return Promise.resolve({});
        }
        return Promise.resolve(portfolio);
      }),
    );
    const repo = render(
      <MemoryRouter initialEntries={["/admin/repositories/13/traffic/history"]}>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/admin/repositories/:id/traffic/history" element={<p>history</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    await user.click(screen.getByRole("menuitem", { name: "Collect this repository" }));
    await waitFor(() => expectCollectionPost(api, 13));
    expect(api).not.toHaveBeenCalledWith("/api/v1/repositories/8/collections", expect.anything());
    repo.unmount();

    api.mockClear();
    api.mockImplementation(
      withAdminOwners((path: string) => {
        if (String(path).includes("/collections") || /\/collect(?:\?|$)/.test(String(path))) {
          return Promise.resolve({});
        }
        return Promise.resolve(portfolio);
      }),
    );
    render(
      <MemoryRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<p>home</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    await user.click(screen.getByRole("menuitem", { name: "Collect 2 repositories" }));
    await waitFor(() =>
      expect(api).toHaveBeenCalledWith(
        "/api/v1/repositories/8/collections",
        expect.objectContaining({ method: "POST" }),
      ),
    );
    expectCollectionPost(api, 13);
  });

  it("shows job progress under the header until the run finishes", async () => {
    const user = userEvent.setup();
    const { timers, spy, clear } = mockLayoutCollectionPoll();
    let phase: "running" | "done" = "running";
    let failPoll = false;
    let bare = false;
    api.mockImplementation(
      withAdminOwners((path: string) => {
        if (failPoll) {
          return Promise.reject(new Error("poll failed"));
        }
        if (
          bare ||
          String(path).includes("/collections") ||
          /\/collect(?:\?|$)/.test(String(path))
        ) {
          return Promise.resolve(bare ? { lastSyncAt: null } : {});
        }
        const running = phase === "running";
        return Promise.resolve({
          ...dashboardReady,
          repositories: [
            {
              ...dashboardReady.repositories[0],
              collectionStatus: running ? "RUNNING" : "SUCCESS",
              jobs: running
                ? [
                    { jobType: "TRAFFIC", status: "SUCCESS" },
                    { jobType: "REFERRERS", status: "FAILED", errorMessage: "rate limit" },
                  ]
                : [{ jobType: "TRAFFIC", status: "SUCCESS" }],
            },
            {
              ...dashboardReady.repositories[0],
              id: 8,
              fullName: "KHolodilin/other",
              collectionStatus: "SUCCESS",
              jobs: [],
            },
          ],
        });
      }),
    );
    const view = render(
      <MemoryRouter initialEntries={["/admin/repositories/13"]}>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/admin/repositories/:id" element={<p>repo</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    expect(
      await screen.findByText(
        "Collecting KHolodilin/spring-transactional-outbox-kafka: Traffic done, Referrers failed: rate limit",
      ),
    ).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Account menu" }));
    await user.click(screen.getByRole("menuitem", { name: "Collect this repository" }));
    await waitFor(() => expectCollectionPost(api, 13));
    await waitFor(() => expect(timers.length).toBeGreaterThan(0));
    const fireTimers = async () => {
      await act(async () => {
        timers.forEach((run) => run());
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
    };
    failPoll = true;
    await fireTimers();
    failPoll = false;
    await fireTimers();
    expect(screen.getByText(/Referrers failed: rate limit/)).toBeInTheDocument();
    bare = true;
    await fireTimers();
    bare = false;
    phase = "done";
    await fireTimers();
    await waitFor(() =>
      expect(screen.queryByText(/Collecting KHolodilin/)).not.toBeInTheDocument(),
    );
    view.unmount();
    expect(clear).toHaveBeenCalled();
    spy.mockRestore();
    clear.mockRestore();
  });

  it("keeps Collect N to the selected owner on Repositories and Portfolio", async () => {
    const user = userEvent.setup();
    // Reproduce Valera's Collect-71: status payload includes foreign atlas seed rows.
    const mixed = {
      lastSyncAt: "2026-09-23T06:00:00Z",
      repositories: [
        {
          ...dashboardReady.repositories[0],
          id: 1,
          fullName: "northstar/alpha",
          collectionStatus: "RUNNING",
          jobs: [{ jobType: "TRAFFIC", status: "RUNNING" }],
        },
        {
          ...dashboardReady.repositories[0],
          id: 2,
          fullName: "northstar/beta",
          collectionStatus: "PLANNED",
          jobs: [],
        },
        { ...dashboardReady.repositories[0], id: 3, fullName: "quasar/alpha" },
        ...Array.from({ length: 69 }, (_, index) => ({
          ...dashboardReady.repositories[0],
          id: 10 + index,
          fullName: `atlas-${String(index % 20).padStart(2, "0")}/repo-${index}`,
          collectionStatus: "SUCCESS",
          jobs: [],
        })),
      ],
    };
    const statusCalls: string[] = [];
    const switchOwners = [
      { id: 1, login: "northstar", type: "User", canManageGitHubAccess: true },
      { id: 2, login: "quasar", type: "User", canManageGitHubAccess: true },
    ];
    api.mockImplementation(
      withAdminOwners((path: string) => {
        const url = String(path);
        if (url.includes("/collections") || /\/collect(?:\?|$)/.test(url)) {
          return Promise.resolve({});
        }
        if (url.includes("/collection-status")) {
          statusCalls.push(url);
          return Promise.resolve(mixed);
        }
        return Promise.resolve(mixed);
      }, switchOwners),
    );

    const adminView = render(
      <MemoryRouter initialEntries={["/admin/owners/northstar/repositories"]}>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/admin/owners/:owner/repositories" element={<p>admin-repos</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    // atlas/* seed rows must not inflate Collect / Collected N (never 71).
    expect(await screen.findByRole("menuitem", { name: "Collect 2 repositories" })).toBeEnabled();
    expect(
      screen.queryByRole("menuitem", { name: "Collect 71 repositories" }),
    ).not.toBeInTheDocument();
    expect(await screen.findByText("Collected 0 of 2")).toBeInTheDocument();
    expect(screen.queryByText(/Collected \d+ of 71/)).not.toBeInTheDocument();
    expect(statusCalls.every((url) => url === "/api/v1/collection-status")).toBe(true);
    expect(statusCalls.some((url) => url.includes("owner="))).toBe(false);
    adminView.unmount();

    const ownerView = render(
      <MemoryRouter initialEntries={["/northstar"]}>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/:owner" element={<p>owner</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menuitem", { name: "Collect 2 repositories" })).toBeEnabled();
    expect(await screen.findByText("Collected 0 of 2")).toBeInTheDocument();
    await user.click(screen.getByRole("menuitem", { name: "Collect 2 repositories" }));
    await waitFor(() => expectCollectionPost(api, 1));
    expectCollectionPost(api, 2);
    expect(api).not.toHaveBeenCalledWith("/api/v1/repositories/10/collections", expect.anything());
    await user.click(screen.getByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menuitem", { name: "Collect 2 repositories" })).toBeInTheDocument();
    expect(statusCalls.every((url) => !url.includes("owner="))).toBe(true);
    ownerView.unmount();
  });

  it("ignores a stale collection-status response so Collect N cannot flip totals", async () => {
    const user = userEvent.setup();
    const { timers, spy, clear } = mockLayoutCollectionPoll();
    const pollResolvers: Array<(value: unknown) => void> = [];
    const runningOne = {
      lastSyncAt: "2026-09-23T06:00:00Z",
      repositories: [
        {
          ...dashboardReady.repositories[0],
          id: 100,
          fullName: "northstar/only",
          collectionStatus: "RUNNING",
          jobs: [{ jobType: "TRAFFIC", status: "RUNNING" }],
        },
      ],
    };
    const staleMany = {
      lastSyncAt: "2026-09-23T05:00:00Z",
      repositories: Array.from({ length: 63 }, (_, index) => ({
        ...dashboardReady.repositories[0],
        id: index + 1,
        fullName: `bulk/repo-${index}`,
        collectionStatus: "SUCCESS",
        jobs: [],
      })),
    };
    let statusCalls = 0;
    api.mockImplementation(
      withAdminOwners((path: string) => {
        if (!String(path).includes("/collection-status")) {
          return Promise.resolve({});
        }
        statusCalls += 1;
        if (statusCalls === 1) {
          return Promise.resolve(runningOne);
        }
        return new Promise((resolve) => {
          pollResolvers.push(resolve);
        });
      }),
    );

    render(
      <MemoryRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<p>home</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByText("Collected 0 of 1")).toBeInTheDocument();
    // Wait for Layout's 2500ms poll registration (not Testing Library waitFor intervals).
    await waitFor(() => expect(timers.length).toBeGreaterThan(0));
    await act(async () => {
      timers.forEach((run) => run());
      await new Promise((resolve) => setTimeout(resolve, 0));
    });
    await waitFor(() => expect(pollResolvers.length).toBe(1));
    await act(async () => {
      timers.forEach((run) => run());
      await new Promise((resolve) => setTimeout(resolve, 0));
    });
    await waitFor(() => expect(pollResolvers.length).toBe(2));
    // Newer poll wins; older in-flight payload must not overwrite Collect N.
    pollResolvers[1](runningOne);
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 0));
    });
    pollResolvers[0](staleMany);
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 0));
    });
    expect(screen.getByText("Collected 0 of 1")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menuitem", { name: "Collect 1 repository" })).toBeInTheDocument();
    expect(
      screen.queryByRole("menuitem", { name: "Collect 63 repositories" }),
    ).not.toBeInTheDocument();
    spy.mockRestore();
    clear.mockRestore();
  });

  it.each([
    ["/KHolodilin/public-repo", [], "You can’t collect this repository."],
    [
      "/KHolodilin/public-repo/traffic/history",
      [
        dashboardReady.repositories[0],
        { ...dashboardReady.repositories[0], id: 8, fullName: "KHolodilin/other" },
      ],
      "You can’t collect this repository.",
    ],
    ["/KHolodilin/public-repo", new Error("Status unavailable"), "Select repositories first"],
  ] as const)("labels disabled Collect on %s after status settles", async (path, rows, label) => {
    const user = userEvent.setup();
    let finishStatus: () => void = () => undefined;
    api.mockImplementation(
      withAdminOwners((url: string) => {
        if (url === "/api/v1/collection-status") {
          return new Promise((resolve, reject) => {
            finishStatus = () => {
              if (rows instanceof Error) {
                reject(rows);
              } else {
                resolve({ lastSyncAt: null, repositories: rows });
              }
            };
          });
        }
        return Promise.resolve({});
      }),
    );
    render(
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route element={<Layout />}>
            <Route path="*" element={<p>page</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menuitem", { name: "Collect repositories" })).toBeDisabled();
    expect(
      screen.queryByRole("menuitem", { name: "You can’t collect this repository." }),
    ).toBeNull();
    await act(() => {
      finishStatus();
      return Promise.resolve();
    });
    const collect = await screen.findByRole("menuitem", { name: label });
    expect(collect).toBeDisabled();
    await user.click(collect);
    expect(api).not.toHaveBeenCalledWith(
      expect.stringMatching(/\/repositories\/\d+\/collections$/),
      expect.anything(),
    );
  });

  it("collects a named HTML repository path using loaded rows", async () => {
    const user = userEvent.setup();
    api.mockImplementation(
      withAdminOwners((path: string) => {
        if (String(path).includes("/collections") || /\/collect(?:\?|$)/.test(String(path))) {
          return Promise.resolve({});
        }
        return Promise.resolve(dashboardReady);
      }),
    );
    render(
      <MemoryRouter
        initialEntries={[
          `/${dashboardReady.repositories[0].fullName.split("/")[0]}/${dashboardReady.repositories[0].fullName.split("/")[1]}`,
        ]}
      >
        <Routes>
          <Route element={<Layout />}>
            <Route path="/:owner/:repo" element={<p>repo</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    await user.click(screen.getByRole("menuitem", { name: "Collect this repository" }));
    await waitFor(() => expectCollectionPost(api, 13));
    expect(api).not.toHaveBeenCalledWith("/api/v1/repositories/8/collections", expect.anything());
  });

  it.each([
    "/admin/repositories?repository=repo",
    "/me/repositories",
    "/admin/owners/KHolodilin/badges?repository=repo",
    "/KHolodilin/repo/not-found",
  ])("has no global Collect fallback at %s", async (path) => {
    const user = userEvent.setup();
    api.mockImplementation(withAdminOwners(() => Promise.resolve(dashboardReady)));
    render(
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route element={<Layout />}>
            <Route path="*" element={<p>page</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menuitem", { name: "Sign out" })).toBeVisible();
    expect(
      screen.queryByRole("menuitem", { name: /collect|select repositories first/i }),
    ).not.toBeInTheDocument();
  });

  it("does not dispatch a different batch from the one advertised by the owner menu", async () => {
    const user = userEvent.setup();
    let rows = dashboardReady.repositories;
    api.mockImplementation(
      withAdminOwners(() => Promise.resolve({ lastSyncAt: null, repositories: rows })),
    );
    render(
      <MemoryRouter initialEntries={["/admin/owners/KHolodilin/repositories"]}>
        <Routes>
          <Route element={<Layout />}>
            <Route path="*" element={<p>page</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    const collect = await screen.findByRole("menuitem", { name: "Collect 1 repository" });
    rows = [{ ...dashboardReady.repositories[0], id: 8, fullName: "KHolodilin/changed" }];
    await user.click(collect);
    expect(await screen.findByText(/Repository selection changed/)).toBeVisible();
    expect(api).not.toHaveBeenCalledWith(
      expect.stringContaining("/collections"),
      expect.anything(),
    );
    await user.click(screen.getByRole("button", { name: "Account menu" }));
    await user.click(screen.getByRole("menuitem", { name: "Collect 1 repository" }));
    await waitFor(() => expectCollectionPost(api, 8));
  });

  it("does not collect when no repository is tracked", async () => {
    const user = userEvent.setup();
    let release: (value: unknown) => void = () => undefined;
    let statusCalls = 0;
    api.mockImplementation(
      withAdminOwners((path: string) => {
        if (String(path).includes("/collections") || /\/collect(?:\?|$)/.test(String(path))) {
          return Promise.resolve({});
        }
        statusCalls += 1;
        if (statusCalls === 1) {
          return new Promise((resolve) => {
            release = resolve;
          });
        }
        return Promise.resolve({ lastSyncAt: null, repositories: [] });
      }),
    );
    render(
      <MemoryRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<p>home</p>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    // Status still pending → rows null → Collect label stays generic.
    await user.click(screen.getByRole("menuitem", { name: "Collect repositories" }));
    await waitFor(() => expect(statusCalls).toBeGreaterThan(1));
    expect(api).not.toHaveBeenCalledWith(
      expect.stringContaining("/collections"),
      expect.anything(),
    );
    release({ lastSyncAt: "2026-09-23T06:00:00Z", repositories: [] });
    await user.click(screen.getByRole("button", { name: "Account menu" }));
    expect(
      await screen.findByRole("menuitem", { name: "Select repositories first" }),
    ).toBeDisabled();
  });

  it("maps referrer icons and colors", () => {
    const { rerender } = render(<ReferrerSourceIcon source="Other" />);
    for (const source of [
      "github.com",
      "chatgpt.com",
      "google.com",
      "reddit.com",
      "linkedin.com",
      "bing.com",
      "stackoverflow.com",
      "dev.to",
      "doubao",
      "example.com",
    ]) {
      rerender(<ReferrerSourceIcon source={source} className="h-4" />);
    }
    expect(referrerLineColor("github.com", 0)).toBe(referrerLineColor("github.com", 20));
    expect(referrerLineColor("unknown", 1)).toBe(referrerLineColor("unknown", 2));
  });

  it("sorts result tables and snapshot cards", async () => {
    const user = userEvent.setup();
    render(
      <MemoryRouter>
        <SearchResultsTable rows={searchResults.rows} repositoryId={13} trackedGithubId={99} />
        <TopicResultsTable rows={topicResults.rows} repositoryId={13} trackedGithubId={99} />
        <SnapshotCards
          repositoryId={13}
          referrers={traffic.referrers}
          referrerSnapshotAt={traffic.referrerSnapshotAt}
          paths={traffic.paths}
          pathSnapshotAt={traffic.pathSnapshotAt}
          showServicePaths
          onShowServicePathsChange={vi.fn()}
        />
      </MemoryRouter>,
    );
    await user.click(screen.getAllByRole("button", { name: /^Stars/ })[0]);
    await user.click(screen.getAllByRole("button", { name: /^Repository/ })[0]);
    await user.click(screen.getAllByRole("button", { name: /^Visitors/ })[0]);
    expect(screen.getByText("Top Referrers")).toBeInTheDocument();
  });

  it("manages growth events and settings", async () => {
    const user = userEvent.setup();
    api.mockResolvedValue([{ repositoryId: 13, eventType: "STAR_MILESTONE", enabled: true }]);
    const onChanged = vi.fn();
    render(
      <GrowthEventsPanel
        repositoryId={13}
        events={[growthEvent, { ...growthEvent, id: 2, source: "GITHUB", title: "Stars" }]}
        onChanged={onChanged}
      />,
    );
    await user.click(screen.getByRole("button", { name: "View all →" }));
    await user.click(screen.getByRole("button", { name: "Close" }));
    await user.click(screen.getByText("LinkedIn launch"));
    expect(screen.getByRole("heading", { name: "2 events" })).toBeInTheDocument();
    expect(screen.getAllByText("Stars").length).toBeGreaterThan(1);
    await user.click(screen.getAllByRole("button", { name: "Edit" })[0]);
    await user.click(screen.getByRole("button", { name: "Cancel" }));
    api.mockResolvedValueOnce({});
    await user.click(screen.getAllByRole("button", { name: "Delete" })[0]);
    await waitForChange(onChanged);

    render(<GrowthEventSettingsCard repositoryId={13} />);
    expect(await screen.findByText("Star milestones")).toBeInTheDocument();
    api.mockResolvedValueOnce([{ repositoryId: 13, eventType: "STAR_MILESTONE", enabled: false }]);
    await user.click(screen.getAllByRole("checkbox")[0]);

    const onClose = vi.fn();
    render(
      <EventDetailsDialog
        repositoryId={13}
        events={[{ ...growthEvent, description: "note", url: "https://example.com" }]}
        onClose={onClose}
        onEdit={vi.fn()}
        onChanged={vi.fn()}
      />,
    );
    expect(screen.getByText("Open link")).toBeInTheDocument();
  });

  it("opens the repo switcher and snapshot history widgets", async () => {
    const user = userEvent.setup();
    render(
      <MemoryRouter>
        <SnapshotHistoryTable kind="referrers" history={snapshotHistory} />
        <SnapshotHistoryTable kind="paths" history={{ ...snapshotHistory, dates: [], rows: [] }} />
        <SnapshotHistoryChart
          title="Referrer Traffic (by day)"
          kind="referrers"
          history={snapshotHistory}
        />
        <PersistentECharts
          chartId="x"
          series={[{ key: "Views", name: "Views" }]}
          option={{ legend: {} }}
        />
      </MemoryRouter>,
    );
    await user.click(screen.getAllByRole("button", { name: /^Views/ })[0]);
    expect(screen.getByText("No snapshots for this period.")).toBeInTheDocument();
  });

  it("uses the mobile ChartCard shell for snapshot history", async () => {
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
    render(
      <MemoryRouter>
        <SnapshotHistoryChart
          title="Referrer Traffic (by day)"
          kind="referrers"
          history={snapshotHistory}
        />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("button", { name: "Chart menu" })).toBeInTheDocument();
    expect(screen.queryByRole("tablist", { name: "Chart series" })).toBeNull();
    await user.click(screen.getByRole("button", { name: "Visitors" }));
    await user.click(screen.getByRole("button", { name: "Views" }));
    await user.click(screen.getByRole("button", { name: /more sources|Select sources/ }));
    expect(screen.getAllByText("Select sources").length).toBeGreaterThan(1);
    vi.unstubAllGlobals();
  });

  it("shows one before and after table for the day's events", async () => {
    api.mockImplementation((url: string) => {
      const path = String(url);
      if (path.includes("traffic-history") || path.includes("traffic")) {
        return Promise.resolve({
          points: [
            { date: "2026-09-30", views: null, visitors: 100, clones: 18, uniqueCloners: null },
            { date: "2026-10-04", views: null, visitors: 20, clones: null, uniqueCloners: null },
            { date: "2026-10-05", views: null, visitors: 340, clones: 40, uniqueCloners: null },
          ],
        });
      }
      if (path.includes("stats-history")) {
        return Promise.resolve({
          points: [
            { date: "2026-09-27", stars: 10 },
            { date: "2026-10-04", stars: 11 },
            { date: "2026-10-11", stars: 17 },
          ],
        });
      }
      if (path.includes("search-queries")) {
        return Promise.resolve([
          {
            query: { name: "outbox" },
            points: [
              { date: "2026-10-04", position: 22 },
              { date: "2026-10-08", position: 14 },
            ],
          },
        ]);
      }
      return Promise.resolve([]);
    });
    render(
      <EventDetailsDialog
        repositoryId={13}
        today="2026-10-12"
        events={[
          { ...growthEvent, eventAt: "2026-10-05T12:00:00Z", title: "README change" },
          {
            ...growthEvent,
            id: 2,
            eventAt: "2026-10-05T15:00:00Z",
            title: "Merged pull request",
            source: "GITHUB",
          },
        ]}
        onClose={vi.fn()}
        onEdit={vi.fn()}
        onChanged={vi.fn()}
      />,
    );
    expect(screen.getByRole("heading", { name: "2 events" })).toBeInTheDocument();
    expect(screen.getByText("README change")).toBeInTheDocument();
    expect(screen.getByText("Merged pull request")).toBeInTheDocument();
    expect(await screen.findByText("A match in time does not prove a cause.")).toBeInTheDocument();
    expect(screen.getByText("120")).toBeInTheDocument();
    expect(screen.getByText("340")).toBeInTheDocument();
    expect(screen.getByText("+220")).toBeInTheDocument();
    expect(screen.getByText("+1")).toBeInTheDocument();
    expect(screen.getByText("+6")).toBeInTheDocument();
    expect(screen.getByText("+5")).toBeInTheDocument();
    expect(screen.getByText("outbox 22 to 14")).toBeInTheDocument();
    expect(screen.getByText("+8")).toBeInTheDocument();
    expect(screen.queryByText(/of 7 days/)).not.toBeInTheDocument();
  });

  it("labels a short after window and missing queries", async () => {
    api.mockResolvedValue([]);
    render(
      <EventDetailsDialog
        repositoryId={13}
        today="2026-10-08"
        events={[{ ...growthEvent, eventAt: "2026-10-05T12:00:00Z", title: "README change" }]}
        onClose={vi.fn()}
        onEdit={vi.fn()}
        onChanged={vi.fn()}
      />,
    );
    expect(await screen.findByText("3 of 7 days")).toBeInTheDocument();
    expect(screen.getByText("No queries")).toBeInTheDocument();
    cleanup();

    api.mockResolvedValue({});
    render(
      <EventDetailsDialog
        repositoryId={13}
        today="2026-10-12"
        events={[]}
        onClose={vi.fn()}
        onEdit={vi.fn()}
        onChanged={vi.fn()}
      />,
    );
    expect(screen.getByRole("heading", { name: "0 events" })).toBeInTheDocument();
    cleanup();

    api.mockResolvedValue({});
    render(
      <EventDetailsDialog
        repositoryId={13}
        today="2026-10-12"
        events={[growthEvent]}
        onClose={vi.fn()}
        onEdit={vi.fn()}
        onChanged={vi.fn()}
      />,
    );
    expect(await screen.findByText("No queries")).toBeInTheDocument();
    cleanup();

    api.mockResolvedValue([{ enabled: true }]);
    render(
      <EventDetailsDialog
        repositoryId={13}
        today="2026-10-12"
        events={[{ ...growthEvent, id: 9, title: "Skipped query shape" }]}
        onClose={vi.fn()}
        onEdit={vi.fn()}
        onChanged={vi.fn()}
      />,
    );
    expect(await screen.findByText("No queries")).toBeInTheDocument();
    cleanup();

    api.mockImplementation((url: string) => {
      if (String(url).includes("search-queries")) {
        return Promise.resolve([
          { query: { name: "outbox" } },
          { query: { name: "outbox" }, points: [{ date: "2026-01-01", position: 3 }] },
        ]);
      }
      return Promise.resolve({ traffic: [], points: [] });
    });
    render(
      <EventDetailsDialog
        repositoryId={13}
        today="2026-10-12"
        events={[{ ...growthEvent, title: "No rank move" }]}
        onClose={vi.fn()}
        onEdit={vi.fn()}
        onChanged={vi.fn()}
      />,
    );
    expect(await screen.findByText("A match in time does not prove a cause.")).toBeInTheDocument();
    expect(screen.queryByText("outbox 3 to 3")).not.toBeInTheDocument();
    expect(screen.queryByText("No queries")).not.toBeInTheDocument();
  });

  it("shows a generic save failure when the create call rejects a non-Error", async () => {
    const user = userEvent.setup();
    api.mockResolvedValue([]);
    render(<GrowthEventsPanel repositoryId={13} events={[growthEvent]} onChanged={vi.fn()} />);
    await user.click(screen.getByRole("button", { name: "+ Add event" }));
    await user.type(screen.getByLabelText(/Title/i), "Launch");
    api.mockRejectedValueOnce("boom");
    await user.click(screen.getByRole("button", { name: "Save" }));
    expect(await screen.findByText("Failed to save event")).toBeInTheDocument();
  });

  it("still shows the comparison when the series cannot be loaded", async () => {
    api.mockRejectedValue(new Error("down"));
    render(
      <EventDetailsDialog
        repositoryId={13}
        today="2026-10-12"
        events={[{ ...growthEvent, eventAt: "2026-10-05T12:00:00Z" }]}
        onClose={vi.fn()}
        onEdit={vi.fn()}
        onChanged={vi.fn()}
      />,
    );
    expect(await screen.findByText("No queries")).toBeInTheDocument();

    const pending: { resolve: (value: unknown) => void; reject: (reason?: unknown) => void }[] = [];
    api.mockImplementation(
      () =>
        new Promise((resolve, reject) => {
          pending.push({ resolve, reject });
        }),
    );
    const late = render(
      <EventDetailsDialog
        repositoryId={13}
        events={[growthEvent]}
        onClose={vi.fn()}
        onEdit={vi.fn()}
        onChanged={vi.fn()}
      />,
    );
    late.unmount();
    pending.forEach((item) => item.resolve({}));
    await act(async () => {
      await Promise.resolve();
    });
    const again: typeof pending = [];
    api.mockImplementation(
      () =>
        new Promise((resolve, reject) => {
          again.push({ resolve, reject });
        }),
    );
    const failed = render(
      <EventDetailsDialog
        repositoryId={13}
        events={[growthEvent]}
        onClose={vi.fn()}
        onEdit={vi.fn()}
        onChanged={vi.fn()}
      />,
    );
    failed.unmount();
    again.forEach((item) => item.reject(new Error("down")));
    await act(async () => {
      await Promise.resolve();
    });
  });
});

async function waitForChange(onChanged: ReturnType<typeof vi.fn>) {
  const { waitFor } = await import("@testing-library/react");
  await waitFor(() => expect(onChanged).toHaveBeenCalled());
}
