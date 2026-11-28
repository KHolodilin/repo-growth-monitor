import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import { dashboardReady, repository, traffic } from "../test/fixtures";
import { respondTrafficResources } from "../test/trafficResources";
import { emptyCursorPage, isOwnersCatalog, respondCatalogResolve } from "../test/repoRoutes";
import { DashboardPage } from "./DashboardPage";
import { RepositoryDetailsPage } from "./RepositoryDetailsPage";

const { api } = vi.hoisted(() => ({ api: vi.fn() }));
vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/api")>();
  return { ...actual, api };
});

const auditLedgerDashboard = {
  ...dashboardReady,
  highlights: {
    rankRise: {
      repositoryId: 13,
      fullName: "northstar/audit-ledger",
      queryName: "ledger",
      fromRank: 22,
      toRank: 14,
    },
    rankDrop: null,
    events: {
      count: 2,
      repositoryId: 13,
      fullName: "northstar/audit-ledger",
      repositoryNames: ["northstar/audit-ledger"],
    },
    visitors: { repositoryId: 13, fullName: "northstar/audit-ledger", growthPercent: 25 },
  },
  repositories: [
    {
      ...dashboardReady.repositories[0],
      fullName: "northstar/audit-ledger",
    },
  ],
};

describe("owner-scoped repository labels", () => {
  it("shows repo name only in the table and KPI highlights (not owner/repo)", async () => {
    api.mockResolvedValue(auditLedgerDashboard);
    render(
      <MemoryRouter initialEntries={["/northstar"]}>
        <Routes>
          <Route path="/:owner" element={<DashboardPage />} />
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("link", { name: "audit-ledger" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "northstar/audit-ledger" })).not.toBeInTheDocument();
    expect(
      screen.getByRole("link", { name: "audit-ledger · ledger 22 → 14" }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole("link", { name: "2 promotion events · audit-ledger" }),
    ).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /audit-ledger ↑ 25%/ })).toBeInTheDocument();
    expect(screen.queryByText("northstar/audit-ledger")).not.toBeInTheDocument();
  });

  it("keeps fullName on multi-owner portfolio table and KPI highlights", async () => {
    api.mockResolvedValue(auditLedgerDashboard);
    render(
      <MemoryRouter>
        <DashboardPage />
      </MemoryRouter>,
    );
    expect(
      await screen.findByRole("link", { name: "northstar/audit-ledger" }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole("link", { name: "northstar/audit-ledger · ledger 22 → 14" }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole("link", { name: "2 promotion events · northstar/audit-ledger" }),
    ).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /northstar\/audit-ledger ↑ 25%/ })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "audit-ledger" })).not.toBeInTheDocument();
  });
});

describe("portfolio highlights", () => {
  it("drops portfolio events that resolve after the page is gone", async () => {
    let release: (rows: unknown) => void = () => undefined;
    api.mockImplementation((path: string) => {
      if (String(path).includes("growth-events")) {
        return new Promise((resolve) => {
          release = resolve;
        });
      }
      return Promise.resolve(dashboardReady);
    });
    const view = render(
      <MemoryRouter>
        <DashboardPage />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("columnheader", { name: "Repository" })).toBeInTheDocument();
    view.unmount();
    release([]);
  });

  it("links the period lines and colors discoverability", async () => {
    const user = userEvent.setup();
    api.mockResolvedValue({
      ...dashboardReady,
      highlights: {
        rankRise: {
          repositoryId: 13,
          fullName: "acme/outbox",
          queryName: "outbox",
          fromRank: 22,
          toRank: 14,
        },
        rankDrop: {
          repositoryId: 8,
          fullName: "acme/kafka",
          queryName: "kafka",
          fromRank: 4,
          toRank: 11,
        },
        events: {
          count: 2,
          repositoryId: 13,
          fullName: "acme/outbox",
          repositoryNames: ["acme/outbox"],
        },
        visitors: { repositoryId: 13, fullName: "acme/outbox", growthPercent: 25 },
      },
      repositories: [
        { ...dashboardReady.repositories[0], discoverabilityPassed: 12, discoverabilityTotal: 13 },
        {
          ...dashboardReady.repositories[0],
          id: 8,
          fullName: "acme/mid",
          visitors: 2,
          discoverabilityPassed: 8,
          discoverabilityTotal: 13,
        },
        {
          ...dashboardReady.repositories[0],
          id: 9,
          fullName: "acme/low",
          visitors: 1,
          discoverabilityPassed: 3,
          discoverabilityTotal: 13,
        },
        {
          ...dashboardReady.repositories[0],
          id: 10,
          fullName: "acme/none",
          visitors: 0,
          discoverabilityPassed: null,
          discoverabilityTotal: null,
        },
      ],
    });
    render(
      <MemoryRouter>
        <DashboardPage />
      </MemoryRouter>,
    );
    expect((await screen.findAllByText("Unique Cloners"))[0]).toBeInTheDocument();
    expect(
      await screen.findByRole("link", { name: "acme/outbox · outbox 22 → 14" }),
    ).toHaveAttribute("href", "/acme/outbox?tab=search");
    expect(screen.getByRole("link", { name: "acme/kafka · kafka 4 → 11" })).toHaveAttribute(
      "href",
      "/acme/kafka?tab=search",
    );
    expect(screen.getByRole("link", { name: "2 promotion events · acme/outbox" })).toHaveAttribute(
      "href",
      "/acme/outbox?tab=growth-events&period=7d",
    );
    expect(screen.getByRole("link", { name: /acme\/outbox ↑ 25%/ })).toHaveAttribute(
      "href",
      "/acme/outbox",
    );
    expect(screen.getByText("12")).toHaveClass("text-emerald-700");
    expect(screen.getByText("8")).toHaveClass("text-amber-600");
    expect(screen.getByText("3")).toHaveClass("text-red-700");
    expect(screen.getByRole("link", { name: "12/13" })).toHaveAttribute(
      "href",
      `/${repository.fullName}?tab=overview&focus=health`,
    );
    const dash = screen.getAllByText("—").find((node) => node.closest("td"));
    expect(dash?.className ?? "").not.toMatch(/emerald|amber|red/);
    expect(
      screen.getByRole("columnheader", { name: "Repository" }).closest("table"),
    ).not.toHaveTextContent("checks");
    await user.click(screen.getByRole("link", { name: "12/13" }));
    await user.click(screen.getByRole("button", { name: /Disc\./ }));
  });

  it("covers a drop without a rise, one promotion event, and a visitor percent that cannot be shown", async () => {
    api.mockResolvedValue({
      ...dashboardReady,
      highlights: {
        rankRise: null,
        rankDrop: {
          repositoryId: 8,
          fullName: "acme/kafka",
          queryName: "kafka",
          fromRank: 4,
          toRank: 11,
        },
        events: {
          count: 1,
          repositoryId: 8,
          fullName: "acme/kafka",
          repositoryNames: ["acme/kafka", "acme/outbox"],
        },
        visitors: { repositoryId: 13, fullName: "acme/outbox", growthPercent: Number.NaN },
      },
    });
    render(
      <MemoryRouter>
        <DashboardPage />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("link", { name: "acme/kafka · kafka 4 → 11" })).toHaveAttribute(
      "href",
      "/acme/kafka?tab=search",
    );
    expect(screen.queryByText("No rank changes")).not.toBeInTheDocument();
    expect(
      screen.getByRole("link", { name: "1 promotion event · acme/kafka, acme/outbox" }),
    ).toHaveAttribute("href", "/acme/kafka?tab=growth-events&period=7d");
    expect(screen.getByText("No visitor growth")).toBeInTheDocument();
  });

  it("opens Growth Events from a legacy events tab and applies period from the URL", async () => {
    api.mockImplementation((path: string) => {
      const url = String(path);
      const catalog = respondCatalogResolve(url);
      if (catalog) return Promise.resolve(catalog);
      if (isOwnersCatalog(url)) return Promise.resolve(emptyCursorPage);
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve(repository);
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) {
        return Promise.resolve(trafficBundle);
      }
      if (url.includes("growth-events")) {
        return Promise.resolve([
          {
            id: "1",
            repositoryId: "13",
            eventAt: "2026-09-23T00:00:00Z",
            title: "Promotion",
            type: "PROMOTION",
            category: "GROWTH",
            source: "MANUAL",
          },
        ]);
      }
      return Promise.resolve([]);
    });
    render(
      <MemoryRouter
        initialEntries={[`/${repository.owner.login}/${repository.name}?tab=events&period=30d`]}
      >
        <Routes>
          <Route path="/:owner/:repository" element={<RepositoryDetailsPage />} />
        </Routes>
      </MemoryRouter>,
    );
    expect(
      await screen.findByRole("button", { name: "Growth Events", pressed: true }),
    ).toBeInTheDocument();
    expect(await screen.findByRole("button", { name: "30d", pressed: true })).toBeInTheDocument();
  });

  it("scrolls overview to repository health from the portfolio link", async () => {
    const scrollIntoView = vi.spyOn(Element.prototype, "scrollIntoView");
    scrollIntoView.mockClear();
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (isOwnersCatalog(url)) return Promise.resolve(emptyCursorPage);
      if (url.endsWith("/repositories/13")) {
        return Promise.resolve(repository);
      }
      const trafficBundle = respondTrafficResources(url, traffic);
      if (trafficBundle !== undefined) {
        return Promise.resolve(trafficBundle);
      }
      return Promise.resolve([]);
    });
    render(
      <MemoryRouter initialEntries={["/admin/repositories/13?tab=overview&focus=health"]}>
        <Routes>
          <Route path="/admin/repositories/:id" element={<RepositoryDetailsPage />} />
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("heading", { name: "Discoverability" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Repository Health" })).not.toBeInTheDocument();
    await waitFor(() => {
      expect(scrollIntoView).toHaveBeenCalled();
    });
    scrollIntoView.mockRestore();
  });
});
