import { describe, expect, it } from "vitest";
import {
  defaultConfig,
  isBadgePeriod,
  isBadgeTheme,
  kitChildConfigs,
  toggleMetric,
  usesDisplayOptions,
  usesKitOptions,
  usesMetrics,
  usesPeriod,
  usesPortfolioOptions,
  usesRepository,
  usesTopOptions,
} from "./config";
import type { ProfileKitConfig } from "./types";

describe("badges config", () => {
  it("builds typed defaults per badge type", () => {
    expect(defaultConfig("PROFILE").type).toBe("PROFILE");
    expect(defaultConfig("REPOSITORY", 9)).toMatchObject({
      type: "REPOSITORY",
      repositoryId: 9,
    });
    expect(defaultConfig("PORTFOLIO_GROWTH").type).toBe("PORTFOLIO_GROWTH");
    expect(defaultConfig("TOP_REPOSITORIES")).toMatchObject({
      count: 6,
      selection: "AUTO",
      showMiniCharts: true,
    });
    expect(defaultConfig("VIEW_COUNTER").type).toBe("VIEW_COUNTER");
    expect(defaultConfig("PROFILE_KIT")).toMatchObject({
      type: "PROFILE_KIT",
      blocks: {
        compactProfile: true,
        repositoryTraffic: true,
        portfolioGrowth: true,
        topRepositories: true,
      },
    });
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

    const kit = defaultConfig("PROFILE_KIT");
    expect(usesKitOptions(kit)).toBe(true);

    const counter = defaultConfig("VIEW_COUNTER");
    expect(usesPeriod(counter)).toBe(false);

    expect(toggleMetric(["STARS"], "FORKS")).toEqual(["STARS", "FORKS"]);
    expect(toggleMetric(["STARS", "FORKS"], "STARS")).toEqual(["FORKS"]);
    expect(toggleMetric(["STARS"], "STARS")).toEqual(["STARS"]);
  });

  it("maps enabled kit blocks to child badge configs in README order", () => {
    const kit = defaultConfig("PROFILE_KIT") as ProfileKitConfig;
    expect(kitChildConfigs(kit).map((item) => item.type)).toEqual([
      "PROFILE",
      "PROFILE",
      "PORTFOLIO_GROWTH",
      "TOP_REPOSITORIES",
    ]);
    const compactOnly = kitChildConfigs({
      ...kit,
      blocks: {
        compactProfile: true,
        repositoryTraffic: false,
        portfolioGrowth: false,
        topRepositories: false,
      },
    });
    expect(compactOnly).toHaveLength(1);
    expect(compactOnly[0]).toMatchObject({
      type: "PROFILE",
      format: "COMPACT",
      metrics: kit.compactMetrics,
    });
    expect(
      kitChildConfigs({
        ...kit,
        blocks: {
          compactProfile: false,
          repositoryTraffic: false,
          portfolioGrowth: false,
          topRepositories: false,
        },
      }),
    ).toEqual([]);
  });
});
