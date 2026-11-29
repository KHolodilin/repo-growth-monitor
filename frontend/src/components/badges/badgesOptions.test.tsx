import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { ApiError } from "../../lib/api";
import { BadgeClickStatistics } from "./BadgeClickStatistics";
import { DisplayOptions } from "./DisplayOptions";
import { PeriodSelector } from "./PeriodSelector";
import { PortfolioGrowthChartOptions } from "./PortfolioGrowthChartOptions";
import { RepositorySelection } from "./RepositorySelection";
import { ThemeSelector } from "./ThemeSelector";
import { TopRepositoriesOptions } from "./TopRepositoriesOptions";
import { defaultConfig } from "../../lib/badges/config";
import type { TopRepositoriesConfig } from "../../lib/badges/types";

const { getBadgeClicks, getBadgeKitClicks } = vi.hoisted(() => ({
  getBadgeClicks: vi.fn(),
  getBadgeKitClicks: vi.fn(),
}));

vi.mock("../../lib/badges/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../../lib/badges/api")>();
  return { ...actual, getBadgeClicks, getBadgeKitClicks };
});

describe("badges option panels", () => {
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
    await user.click(screen.getByRole("button", { name: "7d" }));
    expect(onPeriod).toHaveBeenCalledWith("7d");
    await user.click(screen.getByRole("button", { name: "Auto" }));
    expect(onTheme).toHaveBeenCalledWith("AUTO");
  });

  it("edits display options and repository selection", async () => {
    const user = userEvent.setup();
    const onFormat = vi.fn();
    render(
      <DisplayOptions
        format="STATISTICS_CARD"
        showChange
        showMiniCharts
        includeProfileViews
        allowProfileViews
        onFormat={onFormat}
        onShowChange={vi.fn()}
        onShowMiniCharts={vi.fn()}
        onIncludeProfileViews={vi.fn()}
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

  it("configures top repositories manual order", async () => {
    const user = userEvent.setup();
    const top = defaultConfig("TOP_REPOSITORIES") as TopRepositoriesConfig;
    let repositoryIds = [1, 2];
    const onRepositoryIds = vi.fn((ids: number[]) => {
      repositoryIds = ids;
    });
    const onSelection = vi.fn();
    const props = {
      ...top,
      repositories: [
        { id: 1, name: "one", fullName: "A/one" },
        { id: 2, name: "two", fullName: "A/two" },
        { id: 3, name: "three", fullName: "A/three" },
      ],
      repositoryIds,
      selection: "MANUAL" as const,
      count: 4 as const,
      onCount: vi.fn(),
      onRanking: vi.fn(),
      onSelection,
      onRepositoryIds,
      onShowDescription: vi.fn(),
      onShowLanguage: vi.fn(),
      onExcludeArchived: vi.fn(),
      onExcludeForks: vi.fn(),
      onShowMiniCharts: vi.fn(),
      onExportLayout: vi.fn(),
    };
    const { rerender } = render(<TopRepositoriesOptions {...props} />);
    await user.click(screen.getByLabelText("Include one"));
    expect(onRepositoryIds).toHaveBeenCalledWith([2]);
    rerender(<TopRepositoriesOptions {...props} repositoryIds={[2]} count={4} />);
    await user.click(screen.getByLabelText("Include three"));
    expect(onRepositoryIds).toHaveBeenCalledWith([2, 3]);
    rerender(<TopRepositoriesOptions {...props} repositoryIds={[1, 2, 3]} count={4} />);
    // At capacity for Top 4 with only three repos listed — adding is fine; capacity with count=4
    // and four selected is covered by ignoring a fifth when only three exist. Cap via count=4
    // with four ids:
    rerender(
      <TopRepositoriesOptions
        {...props}
        count={4}
        repositoryIds={[1, 2, 3]}
        repositories={[...props.repositories, { id: 4, name: "four", fullName: "A/four" }]}
      />,
    );
    await user.click(screen.getByLabelText("Include four"));
    expect(onRepositoryIds).toHaveBeenCalledWith([1, 2, 3, 4]);
    rerender(
      <TopRepositoriesOptions
        {...props}
        count={4}
        repositoryIds={[1, 2, 3, 4]}
        repositories={[
          ...props.repositories,
          { id: 4, name: "four", fullName: "A/four" },
          { id: 5, name: "five", fullName: "A/five" },
        ]}
      />,
    );
    await user.click(screen.getByLabelText("Include five"));
    expect(onRepositoryIds).toHaveBeenLastCalledWith([1, 2, 3, 4]);
    rerender(<TopRepositoriesOptions {...props} repositoryIds={[2, 3]} count={4} />);
    await user.click(screen.getByRole("button", { name: "Move three up" }));
    expect(onRepositoryIds).toHaveBeenCalledWith([3, 2]);
    await user.click(screen.getByRole("button", { name: "Automatic" }));
    expect(onSelection).toHaveBeenCalledWith("AUTO");
  });

  it("selects portfolio growth mode", async () => {
    const user = userEvent.setup();
    const onMode = vi.fn();
    render(<PortfolioGrowthChartOptions mode="TOTAL_STARS" onMode={onMode} />);
    await user.click(screen.getByRole("button", { name: "Stars gained per day" }));
    expect(onMode).toHaveBeenCalledWith("STARS_GAINED_PER_DAY");
  });

  it("loads click statistics for badges and kits", async () => {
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

    getBadgeKitClicks.mockRejectedValueOnce(new ApiError(403, "Admin role required"));
    render(
      <BadgeClickStatistics target={{ kind: "kit", id: 9, label: "Kit" }} onClose={vi.fn()} />,
    );
    await waitFor(() => expect(screen.getByRole("alert")).toHaveTextContent("Admin role required"));
  });
});
