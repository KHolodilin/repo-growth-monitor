import type {
  BadgeConfig,
  BadgeMetric,
  BadgePeriod,
  BadgeTheme,
  BadgeType,
  MostUsedLanguagesConfig,
  PortfolioGrowthConfig,
  ProfileBadgeConfig,
  RepositoryBadgeConfig,
  TopRepositoriesConfig,
  ViewCounterConfig,
} from "./types";

export const DEFAULT_BADGE_PERIOD: BadgePeriod = "30d";
export const DEFAULT_BADGE_THEME: BadgeTheme = "DARK";

/** Full Profile statistics-card set (must stay selectable together under the Profile limit). */
export const PROFILE_METRICS: BadgeMetric[] = [
  "STARS",
  "FORKS",
  "WATCHERS",
  "CONTRIBUTORS",
  "PROFILE_VIEWS",
  "REPOSITORIES",
  "VIEWS",
  "VISITORS",
  "CLONES",
  "UNIQUE_CLONERS",
];

export const REPOSITORY_METRICS: BadgeMetric[] = [
  "STARS",
  "FORKS",
  "WATCHERS",
  "CONTRIBUTORS",
  "VIEWS",
  "VISITORS",
  "CLONES",
  "UNIQUE_CLONERS",
];

export const TOP_STATS_METRICS = ["STARS", "FORKS", "WATCHERS", "CONTRIBUTORS"] as const;
export const TOP_TRAFFIC_METRICS = ["VIEWS", "VISITORS", "CLONES", "UNIQUE_CLONERS"] as const;

export const BADGE_TYPE_LABELS: Record<BadgeType, string> = {
  PROFILE: "Profile",
  REPOSITORY: "Repository",
  PORTFOLIO_GROWTH: "Portfolio growth",
  TOP_REPOSITORIES: "Top repositories",
  VIEW_COUNTER: "View counter",
  MOST_USED_LANGUAGES: "Languages",
};

export const METRIC_LABELS: Record<BadgeMetric, string> = {
  STARS: "Stars",
  FORKS: "Forks",
  WATCHERS: "Watchers",
  CONTRIBUTORS: "Contributors",
  VIEWS: "Views",
  VISITORS: "Visitors",
  CLONES: "Clones",
  UNIQUE_CLONERS: "Unique cloners",
  REPOSITORIES: "Repositories",
  PROFILE_VIEWS: "Profile views",
};

export const DEFAULT_BADGE_NAMES: Record<BadgeType, string> = {
  TOP_REPOSITORIES: "Top repositories by stars",
  PROFILE: "Profile statistics",
  REPOSITORY: "Repository statistics",
  PORTFOLIO_GROWTH: "Portfolio star history",
  VIEW_COUNTER: "Profile view counter",
  MOST_USED_LANGUAGES: "Most used languages",
};

export function defaultNameForType(type: BadgeType, ranking?: string): string {
  if (type === "TOP_REPOSITORIES" && ranking && ranking !== "STARS") {
    const label =
      METRIC_LABELS[ranking as BadgeMetric] ?? ranking.toLowerCase().replaceAll("_", " ");
    return `Top repositories by ${label.toLowerCase()}`;
  }
  if (type === "PORTFOLIO_GROWTH" && ranking && ranking !== "STARS") {
    const label =
      METRIC_LABELS[ranking as BadgeMetric] ?? ranking.toLowerCase().replaceAll("_", " ");
    return `Portfolio ${label.toLowerCase()} history`;
  }
  return DEFAULT_BADGE_NAMES[type];
}

export function portfolioDefaultName(metric: BadgeMetric): string {
  return defaultNameForType("PORTFOLIO_GROWTH", metric);
}

export function defaultConfig(type: BadgeType, repositoryId: number | null = null): BadgeConfig {
  const common = {
    name: defaultNameForType(type),
    theme: DEFAULT_BADGE_THEME,
    period: DEFAULT_BADGE_PERIOD,
    showOwner: true,
  };
  switch (type) {
    case "PROFILE":
      return {
        ...common,
        type: "PROFILE",
        format: "STATISTICS_CARD",
        metrics: ["STARS", "FORKS", "VIEWS"],
        showChange: false,
        showMiniCharts: false,
        includeProfileViews: false,
      } satisfies ProfileBadgeConfig;
    case "REPOSITORY":
      return {
        ...common,
        type: "REPOSITORY",
        repositoryId,
        format: "STATISTICS_CARD",
        metrics: ["STARS", "FORKS", "CONTRIBUTORS"],
        showChange: false,
        showMiniCharts: false,
      } satisfies RepositoryBadgeConfig;
    case "PORTFOLIO_GROWTH":
      return {
        ...common,
        type: "PORTFOLIO_GROWTH",
        mode: "TOTAL_STARS",
        metric: "STARS",
      } satisfies PortfolioGrowthConfig;
    case "TOP_REPOSITORIES":
      return {
        ...common,
        type: "TOP_REPOSITORIES",
        count: 3,
        ranking: "STARS",
        selection: "AUTO",
        repositoryIds: [],
        showDescription: false,
        showLanguage: false,
        excludeArchived: true,
        excludeForks: true,
        showMiniCharts: false,
        showPortfolioTotal: true,
        showComparisonBars: true,
      } satisfies TopRepositoriesConfig;
    case "VIEW_COUNTER":
      return {
        ...common,
        type: "VIEW_COUNTER",
      } satisfies ViewCounterConfig;
    case "MOST_USED_LANGUAGES":
      return {
        ...common,
        type: "MOST_USED_LANGUAGES",
        count: 3,
      } satisfies MostUsedLanguagesConfig;
  }
}

export function isBadgePeriod(value: string): value is BadgePeriod {
  return (["7d", "30d", "90d", "1y", "all"] as const).includes(value as BadgePeriod);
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

export function usesLanguagesOptions(config: BadgeConfig): boolean {
  return config.type === "MOST_USED_LANGUAGES";
}

export function usesPortfolioOptions(config: BadgeConfig): boolean {
  return config.type === "PORTFOLIO_GROWTH";
}

export function usesPeriod(config: BadgeConfig): boolean {
  if (config.type === "VIEW_COUNTER" || config.type === "MOST_USED_LANGUAGES") {
    return false;
  }
  if (config.type === "TOP_REPOSITORIES") {
    const ranking = config.ranking;
    return (
      ranking === "VIEWS" ||
      ranking === "VISITORS" ||
      ranking === "CLONES" ||
      ranking === "UNIQUE_CLONERS" ||
      ranking === "STARS_GAINED"
    );
  }
  if (config.type === "PROFILE" || config.type === "REPOSITORY") {
    const hasTraffic = config.metrics.some(
      (m) => m === "VIEWS" || m === "VISITORS" || m === "CLONES" || m === "UNIQUE_CLONERS",
    );
    return hasTraffic || config.showChange || config.showMiniCharts;
  }
  return true;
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

export function metricLimitForFormat(format: "STATISTICS_CARD" | "COMPACT"): number {
  return format === "COMPACT" ? 3 : 8;
}

/** Profile offers PROFILE_VIEWS/REPOSITORIES beyond the repository eight; cap to the offered set. */
export function metricLimitForBadge(
  format: "STATISTICS_CARD" | "COMPACT",
  type: BadgeType,
): number {
  if (format === "COMPACT") {
    return metricLimitForFormat(format);
  }
  if (type === "PROFILE") {
    return PROFILE_METRICS.length;
  }
  return metricLimitForFormat(format);
}
