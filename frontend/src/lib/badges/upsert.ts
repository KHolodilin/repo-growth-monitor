import type { BadgeConfig, BadgeMetric, ProfileKitConfig, TopRankingMetric } from "./types";

/** Wire metric names expected by BadgeUpsertRequest / BadgeConfigFactory. */
export function toWireMetric(metric: BadgeMetric | TopRankingMetric): string {
  if (metric === "CONTRIBUTORS") {
    return "UNIQUE_CONTRIBUTORS";
  }
  return metric;
}

/**
 * Flattens editor BadgeConfig into the admin BadgeUpsertRequest shape.
 * Backend does not accept a nested `{ config }` wrapper.
 */
export function toBadgeUpsertBody(
  config: Exclude<BadgeConfig, ProfileKitConfig>,
  extras: { version?: number; publicProjection?: boolean } = {},
): Record<string, unknown> {
  const body: Record<string, unknown> = {
    type: config.type,
    theme: config.theme,
    period: config.period,
    name: config.name,
    showOwner: config.showOwner,
  };
  if (extras.version != null) {
    body.version = extras.version;
  }
  if (extras.publicProjection != null) {
    body.publicProjection = extras.publicProjection;
  }

  switch (config.type) {
    case "PROFILE":
      body.format = config.format;
      body.metrics = config.metrics.map(toWireMetric);
      body.showChange = config.showChange;
      body.showMiniCharts = config.showMiniCharts;
      body.includeProfileViews = config.includeProfileViews;
      break;
    case "REPOSITORY":
      body.repositoryId = config.repositoryId;
      body.format = config.format;
      body.metrics = config.metrics.map(toWireMetric);
      body.showChange = config.showChange;
      body.showMiniCharts = config.showMiniCharts;
      break;
    case "PORTFOLIO_GROWTH":
      body.portfolioMode = config.mode;
      body.metrics = [toWireMetric(config.metric)];
      break;
    case "TOP_REPOSITORIES":
      body.topCount = config.count;
      body.selectionMode = config.selection === "AUTO" ? "AUTOMATIC" : "MANUAL";
      body.rankBy = toWireMetric(config.ranking);
      body.repositoryIds = config.repositoryIds;
      body.showDescription = config.showDescription;
      body.showLanguage = config.showLanguage;
      body.excludeArchived = config.excludeArchived;
      body.excludeForks = config.excludeForks;
      body.showMiniCharts = config.showMiniCharts;
      body.showPortfolioTotal = config.showPortfolioTotal;
      body.showComparisonBars = config.showComparisonBars;
      break;
    case "VIEW_COUNTER":
      break;
  }
  return body;
}

/** Flattens ProfileKitConfig into KitUpsertRequest fields. */
export function toKitUpsertBody(
  config: ProfileKitConfig,
  extras: { version?: number; published?: boolean; trafficRepositoryId?: number | null } = {},
): Record<string, unknown> {
  const body: Record<string, unknown> = {
    theme: config.theme,
    period: config.period,
    name: config.name,
    showOwner: config.showOwner,
    includeCompactProfile: config.blocks.compactProfile,
    includeRepositoryTraffic: config.blocks.repositoryTraffic,
    includePortfolioGrowth: config.blocks.portfolioGrowth,
    includeTopRepositories: config.blocks.topRepositories,
  };
  if (extras.version != null) {
    body.version = extras.version;
  }
  if (extras.published != null) {
    body.published = extras.published;
  }
  if (extras.trafficRepositoryId != null) {
    body.trafficRepositoryId = extras.trafficRepositoryId;
  }
  return body;
}
