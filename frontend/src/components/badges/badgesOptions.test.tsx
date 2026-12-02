import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { ApiError } from "../../lib/api";
import { BadgeClickStatistics } from "./BadgeClickStatistics";
import { DisplayOptions } from "./DisplayOptions";
import { PeriodSelector } from "./PeriodSelector";
import {
  PortfolioGrowthChartOptions,
  portfolioGroupingCaption,
} from "./PortfolioGrowthChartOptions";
import { RepositorySelection } from "./RepositorySelection";
import { ThemeSelector } from "./ThemeSelector";
import { TopRepositoriesOptions } from "./TopRepositoriesOptions";
import { defaultConfig } from "../../lib/badges/config";
import type { TopRepositoriesConfig } from "../../lib/badges/types";

const { getBadgeClicks } = vi.hoisted(() => ({
  getBadgeClicks: vi.fn(),
}));

vi.mock("../../lib/badges/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../../lib/badges/api")>();
  return { ...actual, getBadgeClicks };
});

describe("badges option panels", () => {
  it("computes portfolio grouping captions for every period and mode", () => {
    expect(portfolioGroupingCaption("7d", "STARS_GAINED_PER_DAY")).toBe("Daily");
    expect(portfolioGroupingCaption("30d", "STARS_GAINED_PER_DAY")).toBe("Daily");
    expect(portfolioGroupingCaption("90d", "STARS_GAINED_PER_DAY")).toBe("Weekly");
    expect(portfolioGroupingCaption("1y", "STARS_GAINED_PER_DAY")).toBe("Monthly");
    expect(portfolioGroupingCaption("all", "STARS_GAINED_PER_DAY")).toBe("Monthly");
    expect(portfolioGroupingCaption("7d", "TOTAL_STARS")).toBe("Daily");
    expect(portfolioGroupingCaption("30d", "TOTAL_STARS")).toBe("Daily");
    expect(portfolioGroupingCaption("90d", "TOTAL_STARS")).toBe("Daily");
    expect(portfolioGroupingCaption("1y", "TOTAL_STARS")).toBe("Weekly");
    expect(portfolioGroupingCaption("all", "TOTAL_STARS")).toBe("Monthly");
  });

  it("selects period and theme", async () => {
    const user = userEvent.setup();
    const onPeriod = vi.fn();
    const onTheme = vi.fn();
    render(
      <>
        <PeriodSelector period="30d" onPeriod={onPeriod} />
        <ThemeSelector theme="LIGHT" onTheme={onTheme} />
      </>,
    );
    cleanup();
    render(<PeriodSelector period="30d" onPeriod={vi.fn()} disabled />);
    expect(screen.getByText("Current totals do not depend on period.")).toBeInTheDocument();
    cleanup();
    render(
      <>
        <PeriodSelector period="30d" onPeriod={onPeriod} />
        <ThemeSelector theme="LIGHT" onTheme={onTheme} />
      </>,
    );
    await user.click(screen.getByRole("button", { name: "7d" }));
    expect(onPeriod).toHaveBeenCalledWith("7d");
    await user.click(screen.getByRole("button", { name: "Auto" }));
    expect(onTheme).toHaveBeenCalledWith("AUTO");
    expect(screen.getByText("Theme")).toBeInTheDocument();
    expect(screen.queryByText(/README width/i)).not.toBeInTheDocument();
  });

  it("edits display options and repository selection", async () => {
    const user = userEvent.setup();
    const onFormat = vi.fn();
    render(
      <DisplayOptions
        format="STATISTICS_CARD"
        showChange
        showMiniCharts
        onFormat={onFormat}
        onShowChange={vi.fn()}
        onShowMiniCharts={vi.fn()}
      />,
    );
    await user.click(screen.getByRole("button", { name: "Compact badge" }));
    expect(onFormat).toHaveBeenCalledWith("COMPACT");

    const onSelect = vi.fn();
    const { rerender } = render(
      <RepositorySelection
        repositories={[{ id: 1, name: "demo", fullName: "A/demo" }]}
        selectedId={null}
        onSelect={onSelect}
      />,
    );
    await user.selectOptions(screen.getByLabelText("Repository"), "1");
    expect(onSelect).toHaveBeenCalledWith(1);
    rerender(
      <RepositorySelection repositories={[]} selectedId={null} onSelect={onSelect} loading />,
    );
    expect(screen.getByRole("status")).toHaveTextContent("Loading repositories");
    rerender(<RepositorySelection repositories={[]} selectedId={null} onSelect={onSelect} />);
    expect(screen.getByText(/No repositories available/)).toBeInTheDocument();
  });

  it("configures top repositories choose mode", async () => {
    const user = userEvent.setup();
    const top = defaultConfig("TOP_REPOSITORIES") as TopRepositoriesConfig;
    let repositoryIds = [1, 2];
    const onRepositoryIds = vi.fn((ids: number[]) => {
      repositoryIds = ids;
    });
    const onSelection = vi.fn();
    const props = {
      count: top.count,
      ranking: top.ranking,
      selection: "MANUAL" as const,
      repositoryIds,
      repositories: [
        { id: 1, name: "one", fullName: "A/one" },
        { id: 2, name: "two", fullName: "A/two" },
        { id: 3, name: "three", fullName: "A/three" },
      ],
      excludeArchived: true,
      excludeForks: true,
      showPortfolioTotal: true,
      showComparisonBars: true,
      showOwner: true,
      onCount: vi.fn(),
      onRanking: vi.fn(),
      onSelection,
      onRepositoryIds,
      onExcludeArchived: vi.fn(),
      onExcludeForks: vi.fn(),
      onShowPortfolioTotal: vi.fn(),
      onShowComparisonBars: vi.fn(),
      onShowOwner: vi.fn(),
    };
    const { rerender } = render(<TopRepositoriesOptions {...props} />);
    expect(screen.getByRole("button", { name: "Choose repositories" })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
    await user.click(screen.getByLabelText("Include one"));
    expect(onRepositoryIds).toHaveBeenCalledWith([2]);
    rerender(<TopRepositoriesOptions {...props} repositoryIds={[2]} count={3} />);
    await user.click(screen.getByLabelText("Include three"));
    expect(onRepositoryIds).toHaveBeenCalledWith([2, 3]);
    rerender(
      <TopRepositoriesOptions
        {...props}
        count={3}
        repositoryIds={[1, 2, 3]}
        repositories={[...props.repositories, { id: 4, name: "four", fullName: "A/four" }]}
      />,
    );
    const callsBeforeCap = onRepositoryIds.mock.calls.length;
    await user.click(screen.getByLabelText("Include four"));
    expect(onRepositoryIds.mock.calls.length).toBe(callsBeforeCap);
    rerender(<TopRepositoriesOptions {...props} repositoryIds={[2, 3]} count={3} />);
    await user.click(screen.getByRole("button", { name: "Move three up" }));
    expect(onRepositoryIds).toHaveBeenCalledWith([3, 2]);
    await user.click(screen.getByRole("button", { name: "Automatic ranking" }));
    expect(onSelection).toHaveBeenCalledWith("AUTO");
  });

  it("selects portfolio growth mode and shows computed grouping", async () => {
    const user = userEvent.setup();
    const onMode = vi.fn();
    const onMetric = vi.fn();
    const { rerender } = render(
      <PortfolioGrowthChartOptions
        period="30d"
        metric="STARS"
        mode="STARS_GAINED_PER_DAY"
        showOwner
        onMetric={onMetric}
        onMode={onMode}
        onShowOwner={vi.fn()}
      />,
    );
    expect(screen.getByText("Daily")).toBeInTheDocument();
    expect(screen.getByText("Repository stats:")).toBeInTheDocument();
    expect(screen.getByText("Profile:")).toBeInTheDocument();
    expect(screen.getByText("Traffic:")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Views" }));
    expect(onMetric).toHaveBeenCalledWith("VIEWS");
    await user.click(screen.getByRole("button", { name: "Repositories" }));
    expect(onMetric).toHaveBeenCalledWith("REPOSITORIES");
    await user.click(screen.getByRole("button", { name: "Total over time" }));
    expect(onMode).toHaveBeenCalledWith("TOTAL_STARS");
    await user.click(screen.getByRole("button", { name: "Star gains" }));
    expect(onMode).toHaveBeenCalledWith("STARS_GAINED_PER_DAY");
    expect(screen.getByText(/All publishable tracked repositories · Stars/)).toBeInTheDocument();

    rerender(
      <PortfolioGrowthChartOptions
        period="90d"
        metric="VIEWS"
        mode="STARS_GAINED_PER_DAY"
        showOwner
        onMetric={onMetric}
        onMode={onMode}
        onShowOwner={vi.fn()}
      />,
    );
    expect(screen.getByText("Weekly")).toBeInTheDocument();
    expect(screen.getByText(/All publishable tracked repositories · Views/)).toBeInTheDocument();
    rerender(
      <PortfolioGrowthChartOptions
        period="1y"
        metric="STARS"
        mode="STARS_GAINED_PER_DAY"
        showOwner
        onMetric={onMetric}
        onMode={onMode}
        onShowOwner={vi.fn()}
      />,
    );
    expect(screen.getByText("Monthly")).toBeInTheDocument();
    rerender(
      <PortfolioGrowthChartOptions
        period="1y"
        metric="STARS"
        mode="TOTAL_STARS"
        showOwner
        onMetric={onMetric}
        onMode={onMode}
        onShowOwner={vi.fn()}
      />,
    );
    expect(screen.getByText("Weekly")).toBeInTheDocument();
    rerender(
      <PortfolioGrowthChartOptions
        period="all"
        metric="STARS"
        mode="TOTAL_STARS"
        showOwner
        onMetric={onMetric}
        onMode={onMode}
        onShowOwner={vi.fn()}
      />,
    );
    expect(screen.getByText("Monthly")).toBeInTheDocument();
  });

  it("covers top ranking legacy labels, over-limit, and move boundaries", async () => {
    const user = userEvent.setup();
    const onRepositoryIds = vi.fn();
    const onCount = vi.fn();
    const onRanking = vi.fn();
    const onSelection = vi.fn();
    const props = {
      count: 4 as TopRepositoriesConfig["count"],
      ranking: "STARS_GAINED" as const,
      selection: "MANUAL" as const,
      repositoryIds: [1, 2, 3, 4, 5],
      repositories: [
        { id: 1, name: "one", fullName: "A/one" },
        { id: 2, name: "two", fullName: "A/two" },
        { id: 3, name: "three", fullName: "A/three" },
        { id: 4, name: "four", fullName: "A/four" },
        { id: 5, name: "five", fullName: "A/five" },
      ],
      excludeArchived: true,
      excludeForks: true,
      showPortfolioTotal: true,
      showComparisonBars: true,
      showOwner: true,
      onCount,
      onRanking,
      onSelection,
      onRepositoryIds,
      onExcludeArchived: vi.fn(),
      onExcludeForks: vi.fn(),
      onShowPortfolioTotal: vi.fn(),
      onShowComparisonBars: vi.fn(),
      onShowOwner: vi.fn(),
    };
    const { rerender } = render(<TopRepositoriesOptions {...props} />);
    expect(screen.getByRole("button", { name: "Legacy: Top 4" })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
    expect(screen.getByText(/Legacy: Stars gained/)).toBeInTheDocument();
    expect(screen.getByRole("alert")).toHaveTextContent(/Remove 1 repositories/);
    rerender(<TopRepositoriesOptions {...props} selection="AUTO" repositoryIds={[]} />);
    expect(screen.getByText(/Highest values first/)).toBeInTheDocument();
    rerender(<TopRepositoriesOptions {...props} selection="MANUAL" />);
    await user.click(screen.getByRole("button", { name: "Clones" }));
    expect(onRanking).toHaveBeenCalledWith("CLONES");
    await user.click(screen.getByRole("button", { name: "5" }));
    expect(onCount).toHaveBeenCalledWith(5);
    await user.click(screen.getByRole("button", { name: "Move five up" }));
    await user.click(screen.getByRole("button", { name: "Move one down" }));
    expect(onRepositoryIds).toHaveBeenCalled();
  });

  it("loads click statistics for badges", async () => {
    const user = userEvent.setup();
    getBadgeClicks.mockResolvedValue({
      period: "30d",
      totalClicks: 2,
      totalLoads: 5,
      points: [{ date: "2026-01-01", clicks: 2, loads: 5 }],
    });
    const onClose = vi.fn();
    render(
      <BadgeClickStatistics
        target={{ kind: "badge", id: 3, label: "Profile (abc)" }}
        onClose={onClose}
      />,
    );
    expect(await screen.findByText("Profile (abc)")).toBeInTheDocument();
    expect(await screen.findByText("2026-01-01")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Close" }));
    expect(onClose).toHaveBeenCalled();

    getBadgeClicks.mockRejectedValueOnce(new ApiError(403, "Admin role required"));
    render(
      <BadgeClickStatistics target={{ kind: "badge", id: 9, label: "Other" }} onClose={vi.fn()} />,
    );
    await waitFor(() => expect(screen.getByRole("alert")).toHaveTextContent("Admin role required"));
  });

  it("ignores click statistics results after unmount and shows generic load errors", async () => {
    let rejectLoad: (reason: unknown) => void = () => undefined;
    getBadgeClicks.mockImplementationOnce(
      () =>
        new Promise((_resolve, reject) => {
          rejectLoad = reject;
        }),
    );
    const { unmount } = render(
      <BadgeClickStatistics target={{ kind: "badge", id: 4, label: "Gone" }} onClose={vi.fn()} />,
    );
    unmount();
    rejectLoad(new Error("late failure"));
    await Promise.resolve();

    getBadgeClicks.mockRejectedValueOnce(new Error("stats down"));
    render(
      <BadgeClickStatistics target={{ kind: "badge", id: 5, label: "Broken" }} onClose={vi.fn()} />,
    );
    await waitFor(() => expect(screen.getByRole("alert")).toHaveTextContent("stats down"));
  });
});
