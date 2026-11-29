import { describe, expect, it } from "vitest";
import { defaultConfig } from "./config";
import { toBadgeUpsertBody, toKitUpsertBody, toWireMetric } from "./upsert";
import type {
  ProfileBadgeConfig,
  ProfileKitConfig,
  RepositoryBadgeConfig,
  TopRepositoriesConfig,
} from "./types";

describe("badge upsert wire mapping", () => {
  it("maps CONTRIBUTORS to UNIQUE_CONTRIBUTORS", () => {
    expect(toWireMetric("CONTRIBUTORS")).toBe("UNIQUE_CONTRIBUTORS");
    expect(toWireMetric("STARS")).toBe("STARS");
  });

  it("flattens PROFILE config with type at the top level", () => {
    const config = defaultConfig("PROFILE") as ProfileBadgeConfig;
    const body = toBadgeUpsertBody(config, { version: 3, publicProjection: false });
    expect(body).toMatchObject({
      type: "PROFILE",
      theme: "LIGHT",
      period: "30d",
      format: "COMPACT",
      metrics: ["STARS", "FORKS", "PROFILE_VIEWS"],
      showChange: true,
      showMiniCharts: false,
      includeProfileViews: true,
      version: 3,
      publicProjection: false,
    });
    expect(body).not.toHaveProperty("config");
  });

  it("flattens REPOSITORY and VIEW_COUNTER configs", () => {
    const repo = defaultConfig("REPOSITORY", 42) as RepositoryBadgeConfig;
    expect(toBadgeUpsertBody(repo)).toMatchObject({
      type: "REPOSITORY",
      repositoryId: 42,
      format: "STATISTICS_CARD",
      metrics: ["VIEWS", "VISITORS", "UNIQUE_CLONERS"],
    });
    expect(toBadgeUpsertBody(defaultConfig("VIEW_COUNTER") as never)).toEqual({
      type: "VIEW_COUNTER",
      theme: "LIGHT",
      period: "30d",
    });
  });

  it("maps TOP_REPOSITORIES selection AUTO to AUTOMATIC and MANUAL as MANUAL", () => {
    const config = defaultConfig("TOP_REPOSITORIES") as TopRepositoriesConfig;
    expect(toBadgeUpsertBody(config)).toMatchObject({
      type: "TOP_REPOSITORIES",
      topCount: 6,
      selectionMode: "AUTOMATIC",
      rankBy: "STARS",
    });
    expect(
      toBadgeUpsertBody({
        ...config,
        selection: "MANUAL",
        ranking: "CONTRIBUTORS" as never,
        repositoryIds: [1, 2],
      }),
    ).toMatchObject({
      selectionMode: "MANUAL",
      rankBy: "UNIQUE_CONTRIBUTORS",
      repositoryIds: [1, 2],
    });
  });

  it("maps portfolio mode and kit blocks to backend field names", () => {
    expect(toBadgeUpsertBody(defaultConfig("PORTFOLIO_GROWTH") as never)).toMatchObject({
      type: "PORTFOLIO_GROWTH",
      portfolioMode: "TOTAL_STARS",
    });
    const kit = defaultConfig("PROFILE_KIT") as ProfileKitConfig;
    expect(toKitUpsertBody(kit, { version: 2, published: true, trafficRepositoryId: 9 })).toMatchObject(
      {
        theme: "LIGHT",
        period: "30d",
        includeCompactProfile: true,
        includeRepositoryTraffic: true,
        includePortfolioGrowth: true,
        includeTopRepositories: true,
        version: 2,
        published: true,
        trafficRepositoryId: 9,
      },
    );
  });
});
