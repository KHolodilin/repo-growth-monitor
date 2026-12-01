import { describe, expect, it } from "vitest";
import {
  BADGE_TYPE_LABELS,
  defaultConfig,
  defaultNameForType,
  isBadgePeriod,
  isBadgeTheme,
  kitChildConfigs,
  portfolioDefaultName,
  metricLimitForBadge,
  metricLimitForFormat,
  toggleMetric,
  usesDisplayOptions,
  usesKitOptions,
  usesMetrics,
  usesPeriod,
  usesPortfolioOptions,
  usesRepository,
  usesTopOptions,
} from "./config";
import type { BadgeConfig, ProfileKitConfig } from "./types";

describe("badges config", () => {
  it("builds typed defaults per badge type", () => {
    expect(defaultConfig("PROFILE")).toMatchObject({
      type: "PROFILE",
      theme: "DARK",
      format: "STATISTICS_CARD",
      showOwner: true,
      showChange: false,
    });
    expect(defaultConfig("REPOSITORY", 9)).toMatchObject({
      type: "REPOSITORY",
      repositoryId: 9,
    });
    expect(defaultConfig("PORTFOLIO_GROWTH").type).toBe("PORTFOLIO_GROWTH");
    expect(defaultConfig("TOP_REPOSITORIES")).toMatchObject({
      count: 3,
      selection: "AUTO",
      showPortfolioTotal: true,
      showComparisonBars: true,
      showMiniCharts: false,
    });
    expect(defaultConfig("VIEW_COUNTER").type).toBe("VIEW_COUNTER");
    expect(defaultConfig("PROFILE_KIT")).toMatchObject({
      type: "PROFILE_KIT",
      layout: "WRAP",
      blocks: {
        compactProfile: true,
        repositoryTraffic: true,
        portfolioGrowth: true,
        topRepositories: true,
      },
    });
  });

  it("uses Portfolio growth label without chart", () => {
    expect(BADGE_TYPE_LABELS.PORTFOLIO_GROWTH).toBe("Portfolio growth");
  });

  it("builds default names from non-star top rankings", () => {
    expect(defaultNameForType("TOP_REPOSITORIES", "STARS")).toBe("Top repositories by stars");
    expect(defaultNameForType("TOP_REPOSITORIES", "VISITORS")).toBe("Top repositories by visitors");
    expect(defaultNameForType("TOP_REPOSITORIES", "UNIQUE_CONTRIBUTORS")).toBe(
      "Top repositories by unique contributors",
    );
  });

  it("builds portfolio names from the single selected metric", () => {
    expect(defaultNameForType("PORTFOLIO_GROWTH", "STARS")).toBe("Portfolio star history");
    expect(defaultNameForType("PORTFOLIO_GROWTH", "VIEWS")).toBe("Portfolio views history");
    expect(defaultNameForType("PORTFOLIO_GROWTH", "SOME_NEW_METRIC")).toBe(
      "Portfolio some new metric history",
    );
    expect(portfolioDefaultName("FORKS")).toBe("Portfolio forks history");
  });

  it("validates periods and themes", () => {
    expect(isBadgePeriod("30d")).toBe(true);
    expect(isBadgePeriod("1d")).toBe(false);
    expect(isBadgeTheme("AUTO")).toBe(true);
    expect(isBadgeTheme("sepia")).toBe(false);
  });

  it("reports applicable settings and toggles compact metrics", () => {
    const profile = defaultConfig("PROFILE");
    expect(usesMetrics(profile)).toBe(true);
    expect(usesDisplayOptions(profile)).toBe(true);
    expect(usesPeriod(profile)).toBe(true);
    expect(usesRepository(profile)).toBe(false);

    const repo = defaultConfig("REPOSITORY", 1);
    expect(usesRepository(repo)).toBe(true);

    const growth = defaultConfig("PORTFOLIO_GROWTH");
    expect(usesPortfolioOptions(growth)).toBe(true);

    const top = defaultConfig("TOP_REPOSITORIES");
    expect(usesTopOptions(top)).toBe(true);
    expect(usesPeriod(top)).toBe(false);
    expect(
      usesPeriod({
        ...top,
        ranking: "STARS_GAINED",
      } as BadgeConfig),
    ).toBe(true);
    expect(
      usesPeriod({
        ...top,
        ranking: "CLONES",
      } as BadgeConfig),
    ).toBe(true);
    expect(
      usesPeriod({
        ...top,
        ranking: "UNIQUE_CLONERS",
      } as BadgeConfig),
    ).toBe(true);
    expect(
      usesPeriod({
        ...defaultConfig("PROFILE"),
        metrics: ["CLONES"],
      } as BadgeConfig),
    ).toBe(true);
    expect(
      usesPeriod({
        ...defaultConfig("PROFILE"),
        metrics: ["STARS"],
        showChange: true,
      } as BadgeConfig),
    ).toBe(true);
    expect(
      usesPeriod({
        ...defaultConfig("REPOSITORY", 1),
        metrics: ["VIEWS"],
        showMiniCharts: true,
      } as BadgeConfig),
    ).toBe(true);

    const kit = defaultConfig("PROFILE_KIT");
    expect(usesKitOptions(kit)).toBe(true);

    const counter = defaultConfig("VIEW_COUNTER");
    expect(usesPeriod(counter)).toBe(false);

    expect(toggleMetric(["STARS"], "FORKS")).toEqual(["STARS", "FORKS"]);
    expect(toggleMetric(["STARS", "FORKS"], "STARS")).toEqual(["FORKS"]);
    expect(toggleMetric(["STARS"], "STARS")).toEqual(["STARS"]);
  });

  it("limits statistics-card metrics to eight and compact to three", () => {
    expect(metricLimitForFormat("STATISTICS_CARD")).toBe(8);
    expect(metricLimitForFormat("COMPACT")).toBe(3);
    expect(metricLimitForBadge("STATISTICS_CARD", "REPOSITORY")).toBe(8);
    expect(metricLimitForBadge("STATISTICS_CARD", "PROFILE")).toBe(10);
    expect(metricLimitForBadge("COMPACT", "PROFILE")).toBe(3);
  });

  it("maps enabled kit blocks to child badge configs in README order", () => {
    const kit = defaultConfig("PROFILE_KIT") as ProfileKitConfig;
    expect(kitChildConfigs(kit).map((item) => item.type)).toEqual([
      "PROFILE",
      "PROFILE",
      "PORTFOLIO_GROWTH",
      "TOP_REPOSITORIES",
    ]);
    expect(kitChildConfigs(kit).every((item) => item.showOwner)).toBe(true);
  });
});
