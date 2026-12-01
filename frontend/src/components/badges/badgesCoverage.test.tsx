import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { BadgeClickStatistics } from "./BadgeClickStatistics";
import { BadgePreview } from "./BadgePreview";
import { EmbedCodePanel } from "./EmbedCodePanel";
import { ThemeSelector } from "./ThemeSelector";
import { ProfileKitOptions } from "./ProfileKitOptions";
import { TopRepositoriesOptions } from "./TopRepositoriesOptions";
import { defaultConfig } from "../../lib/badges/config";
import type { TopRepositoriesConfig } from "../../lib/badges/types";

const { getBadgeClicks, getBadgeKitClicks, copyText } = vi.hoisted(() => ({
  getBadgeClicks: vi.fn(),
  getBadgeKitClicks: vi.fn(),
  copyText: vi.fn(),
}));

vi.mock("../../lib/badges/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../../lib/badges/api")>();
  return { ...actual, getBadgeClicks, getBadgeKitClicks, copyText };
});

describe("badges coverage edges", () => {
  it("covers preview defaults, theme auto hint, and embed empty copy", async () => {
    const user = userEvent.setup();
    render(<BadgePreview status="forbidden" svg={null} message={null} />);
    expect(screen.getByRole("alert")).toHaveTextContent("Admin access required");
    cleanup();
    render(<BadgePreview status="error" svg={null} message={null} />);
    expect(screen.getByRole("alert")).toHaveTextContent("Preview unavailable");
    cleanup();
    render(<BadgePreview status="empty" svg={null} message={null} />);
    expect(screen.getByText(/Configure a badge/)).toBeInTheDocument();
    cleanup();
    render(
      <BadgePreview
        status="partial"
        svg={'<svg data-status="partial"><text>p</text></svg>'}
        message="Partial"
      />,
    );
    expect(screen.getByRole("status")).toHaveTextContent("Partial");
    cleanup();
    render(<BadgePreview status="loading" svg={"<svg><text>old</text></svg>"} message={null} />);
    expect(screen.getByText(/Updating preview/)).toBeInTheDocument();
    cleanup();

    const onTheme = vi.fn();
    render(<ThemeSelector theme="AUTO" onTheme={onTheme} />);
    expect(screen.getByText(/GitHub README picture markup/)).toBeInTheDocument();

    render(<EmbedCodePanel markdown={null} />);
    expect(screen.getByRole("button", { name: "Copy README markdown" })).toBeDisabled();
    cleanup();
    copyText.mockResolvedValue(true);
    render(<EmbedCodePanel markdown={null} loading />);
    expect(screen.getByRole("status")).toHaveTextContent("Loading embed code");
    await user.click(screen.getByRole("button", { name: "Copy README markdown" }));
    expect(copyText).not.toHaveBeenCalled();
  });

  it("covers click stats error and period change", async () => {
    const user = userEvent.setup();
    getBadgeClicks
      .mockResolvedValueOnce({
        period: "30d",
        totalClicks: 1,
        totalLoads: 1,
        points: [{ date: "2026-01-02", clicks: 1, loads: 1 }],
        blocks: [{ badgeId: 1, type: "PROFILE", clicks: 1, loads: 1 }],
      })
      .mockRejectedValueOnce(new Error("stats down"));
    render(
      <BadgeClickStatistics
        target={{ kind: "badge", id: 3, label: "Profile" }}
        onClose={vi.fn()}
      />,
    );
    expect(await screen.findByText("2026-01-02")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "7d" }));
    await waitFor(() => expect(screen.getByRole("alert")).toHaveTextContent("stats down"));
  });

  it("ignores click stats after unmount", async () => {
    let resolve: (value: unknown) => void = () => undefined;
    getBadgeClicks.mockImplementationOnce(
      () =>
        new Promise((r) => {
          resolve = r;
        }),
    );
    const { unmount } = render(
      <BadgeClickStatistics
        target={{ kind: "badge", id: 8, label: "Profile" }}
        onClose={vi.fn()}
      />,
    );
    unmount();
    resolve({
      period: "30d",
      totalClicks: 1,
      totalLoads: 1,
      points: [],
    });
    await waitFor(() => expect(getBadgeClicks).toHaveBeenCalled());
    cleanup();
  });

  it("covers click stats non-array points, generic errors, and abort", async () => {
    getBadgeClicks.mockResolvedValueOnce({
      period: "30d",
      totalClicks: 4,
      totalLoads: 5,
      points: null,
    });
    render(
      <BadgeClickStatistics
        target={{ kind: "badge", id: 4, label: "Profile" }}
        onClose={vi.fn()}
      />,
    );
    expect(await screen.findByText("4")).toBeInTheDocument();
    expect(screen.getByText("5")).toBeInTheDocument();
    expect(screen.queryByRole("table")).not.toBeInTheDocument();
    cleanup();

    getBadgeClicks.mockRejectedValueOnce("stats-offline");
    render(
      <BadgeClickStatistics
        target={{ kind: "badge", id: 5, label: "Profile" }}
        onClose={vi.fn()}
      />,
    );
    expect(await screen.findByRole("alert")).toHaveTextContent("Failed to load click statistics");
    cleanup();

    let resolveClicks: (value: unknown) => void = () => undefined;
    getBadgeClicks.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveClicks = resolve;
        }),
    );
    const { unmount } = render(
      <BadgeClickStatistics
        target={{ kind: "badge", id: 6, label: "Profile" }}
        onClose={vi.fn()}
      />,
    );
    expect(screen.getByText(/Loading statistics/)).toBeInTheDocument();
    unmount();
    resolveClicks({
      period: "30d",
      totalClicks: 9,
      totalLoads: 9,
      points: [{ date: "2026-02-01", clicks: 9, loads: 9 }],
    });
    await waitFor(() => expect(getBadgeClicks).toHaveBeenCalled());
  });

  it("covers display options mini charts switch", async () => {
    const user = userEvent.setup();
    const { DisplayOptions } = await import("./DisplayOptions");
    const onShowMiniCharts = vi.fn();
    const { rerender } = render(
      <DisplayOptions
        format="COMPACT"
        showChange={false}
        showMiniCharts={false}
        onFormat={vi.fn()}
        onShowChange={vi.fn()}
        onShowMiniCharts={onShowMiniCharts}
      />,
    );
    expect(screen.queryByRole("switch", { name: "Mini charts" })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Statistics card" }));
    rerender(
      <DisplayOptions
        format="STATISTICS_CARD"
        showChange={false}
        showMiniCharts={false}
        onFormat={vi.fn()}
        onShowChange={vi.fn()}
        onShowMiniCharts={onShowMiniCharts}
      />,
    );
    await user.click(screen.getByRole("switch", { name: "Mini charts" }));
    expect(onShowMiniCharts).toHaveBeenCalledWith(true);
  });

  it("covers theme auto preview, embed copy failure, portfolio growth, and kit layout", async () => {
    const user = userEvent.setup();
    render(<ThemeSelector theme="AUTO" onTheme={vi.fn()} />);
    expect(screen.getByText(/GitHub README picture markup/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "View as Light" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "View as Dark" })).not.toBeInTheDocument();
    cleanup();

    copyText.mockResolvedValueOnce(false);
    render(<EmbedCodePanel markdown="![x](y)" />);
    await user.click(screen.getByRole("button", { name: "Copy README markdown" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(/Could not copy to clipboard/);
    cleanup();

    const { PortfolioGrowthChartOptions } = await import("./PortfolioGrowthChartOptions");
    const onMode = vi.fn();
    const onShowOwner = vi.fn();
    render(
      <PortfolioGrowthChartOptions
        metric="VIEWS"
        mode="TOTAL_STARS"
        showOwner
        onMetric={vi.fn()}
        onMode={onMode}
        onShowOwner={onShowOwner}
      />,
    );
    await user.click(screen.getByRole("button", { name: "Gained per day" }));
    expect(onMode).toHaveBeenCalledWith("STARS_GAINED_PER_DAY");
    await user.click(screen.getByRole("switch", { name: "Show owner" }));
    expect(onShowOwner).toHaveBeenCalledWith(false);
    cleanup();

    const kit = defaultConfig("PROFILE_KIT");
    if (kit.type !== "PROFILE_KIT") {
      throw new Error("expected kit");
    }
    const onLayout = vi.fn();
    const onGrowthMode = vi.fn();
    const onTopCount = vi.fn();
    const { ProfileKitOptions } = await import("./ProfileKitOptions");
    render(
      <ProfileKitOptions
        blocks={kit.blocks}
        compactMetrics={kit.compactMetrics}
        trafficMetrics={kit.trafficMetrics}
        topCount={kit.topCount}
        growthMode={kit.growthMode}
        layout={kit.layout}
        showOwner={kit.showOwner}
        onBlocks={vi.fn()}
        onCompactMetrics={vi.fn()}
        onTrafficMetrics={vi.fn()}
        onTopCount={onTopCount}
        onGrowthMode={onGrowthMode}
        onLayout={onLayout}
        onShowOwner={vi.fn()}
      />,
    );
    await user.click(screen.getByRole("button", { name: "Move Portfolio growth up" }));
    await user.click(screen.getByRole("button", { name: "Stack vertically" }));
    expect(onLayout).toHaveBeenCalledWith("STACK");
    await user.click(screen.getByRole("button", { name: "Gained per day" }));
    expect(onGrowthMode).toHaveBeenCalledWith("STARS_GAINED_PER_DAY");
    await user.click(screen.getByRole("button", { name: "3" }));
    expect(onTopCount).toHaveBeenCalledWith(3);
    cleanup();

    const onRetry = vi.fn();
    render(<BadgePreview status="error" svg={null} message="Preview down" onRetry={onRetry} />);
    await user.click(screen.getByRole("button", { name: "Retry" }));
    expect(onRetry).toHaveBeenCalled();
    cleanup();

    render(
      <BadgePreview
        status="ready"
        svg={'<html><body data-rgm-top-repos="1">kit</body></html>'}
        contentType="text/html"
        message={null}
      />,
    );
    expect(screen.getByTitle("Badge preview")).toBeInTheDocument();
    cleanup();

    render(
      <BadgePreview
        status="ready"
        svg={'<svg data-rgm-top-repos="1"><text>t</text></svg>'}
        contentType="image/svg+xml"
        message={null}
      />,
    );
    expect(screen.getByTitle("Badge preview")).toBeInTheDocument();
  });

  it("covers profile kit block reorder and metric caps", async () => {
    const user = userEvent.setup();
    const kit = defaultConfig("PROFILE_KIT");
    if (kit.type !== "PROFILE_KIT") {
      throw new Error("expected kit");
    }
    const blocks = {
      compactProfile: true,
      repositoryTraffic: true,
      portfolioGrowth: false,
      topRepositories: false,
    };
    const onBlocks = vi.fn();
    const onCompactMetrics = vi.fn();
    const { rerender } = render(
      <ProfileKitOptions
        blocks={{
          compactProfile: true,
          repositoryTraffic: false,
          portfolioGrowth: false,
          topRepositories: false,
        }}
        compactMetrics={["STARS", "FORKS", "WATCHERS"]}
        trafficMetrics={kit.trafficMetrics}
        topCount={kit.topCount}
        growthMode={kit.growthMode}
        layout={kit.layout}
        showOwner={kit.showOwner}
        onBlocks={onBlocks}
        onCompactMetrics={onCompactMetrics}
        onTrafficMetrics={vi.fn()}
        onTopCount={vi.fn()}
        onGrowthMode={vi.fn()}
        onLayout={vi.fn()}
        onShowOwner={vi.fn()}
      />,
    );
    await user.click(screen.getByLabelText("Summary"));
    expect(onBlocks).not.toHaveBeenCalled();
    rerender(
      <ProfileKitOptions
        blocks={blocks}
        compactMetrics={["STARS", "FORKS", "WATCHERS"]}
        trafficMetrics={kit.trafficMetrics}
        topCount={kit.topCount}
        growthMode={kit.growthMode}
        layout={kit.layout}
        showOwner={kit.showOwner}
        onBlocks={onBlocks}
        onCompactMetrics={onCompactMetrics}
        onTrafficMetrics={vi.fn()}
        onTopCount={vi.fn()}
        onGrowthMode={vi.fn()}
        onLayout={vi.fn()}
        onShowOwner={vi.fn()}
      />,
    );
    await user.click(screen.getByRole("button", { name: "Contributors" }));
    expect(onCompactMetrics).not.toHaveBeenCalled();
    await user.click(screen.getByRole("button", { name: "Move Summary down" }));
    await user.click(screen.getByRole("button", { name: "Move Summary up" }));
    await user.click(screen.getByRole("button", { name: "Move Traffic down" }));
  });

  it("covers top repo move boundaries", async () => {
    const user = userEvent.setup();
    const top = defaultConfig("TOP_REPOSITORIES") as TopRepositoriesConfig;
    const onRepositoryIds = vi.fn();
    render(
      <TopRepositoriesOptions
        count={top.count}
        ranking={top.ranking}
        selection="MANUAL"
        repositoryIds={[1]}
        repositories={[{ id: 1, name: "one", fullName: "A/one" }]}
        excludeArchived
        excludeForks
        showPortfolioTotal
        showComparisonBars
        showOwner
        onCount={vi.fn()}
        onRanking={vi.fn()}
        onSelection={vi.fn()}
        onRepositoryIds={onRepositoryIds}
        onExcludeArchived={vi.fn()}
        onExcludeForks={vi.fn()}
        onShowPortfolioTotal={vi.fn()}
        onShowComparisonBars={vi.fn()}
        onShowOwner={vi.fn()}
      />,
    );
    await user.click(screen.getByRole("button", { name: "Move one up" }));
    await user.click(screen.getByRole("button", { name: "Move one down" }));
    expect(onRepositoryIds).not.toHaveBeenCalled();
  });
});
