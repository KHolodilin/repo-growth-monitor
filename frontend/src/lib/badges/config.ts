import type {
  BadgeConfig,
  BadgeMetric,
  BadgePeriod,
  BadgeTheme,
  BadgeType,
  PortfolioGrowthConfig,
  ProfileBadgeConfig,
  ProfileKitConfig,
  RepositoryBadgeConfig,
  TopRepositoriesConfig,
  ViewCounterConfig,
} from "./types";

export const DEFAULT_BADGE_PERIOD: BadgePeriod = "30d";
export const DEFAULT_BADGE_THEME: BadgeTheme = "LIGHT";

export const PROFILE_METRICS: BadgeMetric[] = [
  "STARS",
  "FORKS",
  "WATCHERS",
  "CONTRIBUTORS",
  "VIEWS",
  "VISITORS",
  "UNIQUE_CLONERS",
  "REPOSITORIES",
  "PROFILE_VIEWS",
];

export const REPOSITORY_METRICS: BadgeMetric[] = [
  "STARS",
  "FORKS",
  "WATCHERS",
  "CONTRIBUTORS",
  "VIEWS",
  "VISITORS",
  "UNIQUE_CLONERS",
];

export const KIT_COMPACT_DEFAULT: BadgeMetric[] = ["STARS", "FORKS", "PROFILE_VIEWS"];
export const KIT_TRAFFIC_DEFAULT: BadgeMetric[] = ["VIEWS", "VISITORS", "UNIQUE_CLONERS"];

export const BADGE_TYPE_LABELS: Record<BadgeType, string> = {
  PROFILE: "Profile",
  REPOSITORY: "Repository",
  PORTFOLIO_GROWTH: "Portfolio growth chart",
  TOP_REPOSITORIES: "Top repositories",
  VIEW_COUNTER: "View counter",
  PROFILE_KIT: "Profile kit",
};

export const METRIC_LABELS: Record<BadgeMetric, string> = {
  STARS: "Stars",
  FORKS: "Forks",
  WATCHERS: "Watchers",
  CONTRIBUTORS: "Unique Contributors",
  VIEWS: "Views",
  VISITORS: "Visitors",
  UNIQUE_CLONERS: "Unique Cloners",
  REPOSITORIES: "Repositories",
  PROFILE_VIEWS: "Profile views",
};

export function defaultConfig(type: BadgeType, repositoryId: number | null = null): BadgeConfig {
  const common = { theme: DEFAULT_BADGE_THEME, period: DEFAULT_BADGE_PERIOD };
  switch (type) {
    case "PROFILE":
      return {
        ...common,
        type: "PROFILE",
        format: "COMPACT",
        metrics: ["STARS", "FORKS", "PROFILE_VIEWS"],
        showChange: true,
        showMiniCharts: false,
        includeProfileViews: true,
      } satisfies ProfileBadgeConfig;
    case "REPOSITORY":
      return {
        ...common,
        type: "REPOSITORY",
        repositoryId,
        format: "STATISTICS_CARD",
        metrics: ["VIEWS", "VISITORS", "UNIQUE_CLONERS"],
        showChange: true,
        showMiniCharts: true,
      } satisfies RepositoryBadgeConfig;
    case "PORTFOLIO_GROWTH":
      return {
        ...common,
        type: "PORTFOLIO_GROWTH",
        mode: "TOTAL_STARS",
      } satisfies PortfolioGrowthConfig;
    case "TOP_REPOSITORIES":
      return {
        ...common,
        type: "TOP_REPOSITORIES",
        count: 6,
        ranking: "STARS",
        selection: "AUTO",
        repositoryIds: [],
        showDescription: true,
        showLanguage: true,
        excludeArchived: true,
        excludeForks: true,
        showMiniCharts: false,
        exportLayout: "IMAGE",
      } satisfies TopRepositoriesConfig;
    case "VIEW_COUNTER":
      return {
        ...common,
        type: "VIEW_COUNTER",
      } satisfies ViewCounterConfig;
    case "PROFILE_KIT":
      return {
        ...common,
        type: "PROFILE_KIT",
        blocks: {
          compactProfile: true,
          repositoryTraffic: true,
          portfolioGrowth: true,
          topRepositories: true,
        },
        compactMetrics: [...KIT_COMPACT_DEFAULT],
        trafficMetrics: [...KIT_TRAFFIC_DEFAULT],
        topCount: 6,
        growthMode: "TOTAL_STARS",
      } satisfies ProfileKitConfig;
  }
}

export function isBadgePeriod(value: string): value is BadgePeriod {
  return (["7d", "30d", "90d", "all"] as const).includes(value as BadgePeriod);
}

export function isBadgeTheme(value: string): value is BadgeTheme {
  return (["LIGHT", "DARK", "AUTO"] as const).includes(value as BadgeTheme);
}

export function usesRepository(config: BadgeConfig): boolean {
  return config.type === "REPOSITORY";
}

export function usesMetrics(config: BadgeConfig): boolean {
  return config.type === "PROFILE" || config.type === "REPOSITORY";
}

export function usesDisplayOptions(config: BadgeConfig): boolean {
  return config.type === "PROFILE" || config.type === "REPOSITORY";
}

export function usesTopOptions(config: BadgeConfig): boolean {
  return config.type === "TOP_REPOSITORIES";
}

export function usesPortfolioOptions(config: BadgeConfig): boolean {
  return config.type === "PORTFOLIO_GROWTH";
}

export function usesKitOptions(config: BadgeConfig): boolean {
  return config.type === "PROFILE_KIT";
}

/**
 * Maps enabled Profile kit blocks to child badge configs in README order.
 * Reuses the same shapes previewed/rendered for standalone badges — no kit SVG path.
 */
export function kitChildConfigs(
  kit: ProfileKitConfig,
): Exclude<BadgeConfig, ProfileKitConfig>[] {
  const common = { theme: kit.theme, period: kit.period };
  const children: Exclude<BadgeConfig, ProfileKitConfig>[] = [];

  if (kit.blocks.compactProfile) {
    children.push({
      ...common,
      type: "PROFILE",
      format: "COMPACT",
      metrics: [...kit.compactMetrics],
      showChange: false,
      showMiniCharts: false,
      includeProfileViews: kit.compactMetrics.includes("PROFILE_VIEWS"),
    });
  }
  if (kit.blocks.repositoryTraffic) {
    children.push({
      ...common,
      type: "PROFILE",
      format: "STATISTICS_CARD",
      metrics: [...kit.trafficMetrics],
      showChange: true,
      showMiniCharts: true,
      includeProfileViews: false,
    });
  }
  if (kit.blocks.portfolioGrowth) {
    children.push({
      ...common,
      type: "PORTFOLIO_GROWTH",
      mode: kit.growthMode,
    });
  }
  if (kit.blocks.topRepositories) {
    children.push({
      ...common,
      type: "TOP_REPOSITORIES",
      count: kit.topCount,
      ranking: "STARS",
      selection: "AUTO",
      repositoryIds: [],
      showDescription: true,
      showLanguage: true,
      excludeArchived: true,
      excludeForks: true,
      showMiniCharts: true,
      exportLayout: "IMAGE",
    });
  }
  return children;
}

export function usesPeriod(config: BadgeConfig): boolean {
  return config.type !== "VIEW_COUNTER";
}

/** Compact may include several metrics in one image. */
export function toggleMetric(metrics: BadgeMetric[], metric: BadgeMetric): BadgeMetric[] {
  if (metrics.includes(metric)) {
    if (metrics.length === 1) {
      return metrics;
    }
    return metrics.filter((item) => item !== metric);
  }
  return [...metrics, metric];
}
