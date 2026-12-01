/** Badge calendar periods (product subset; default 30d). */
export const BADGE_PERIODS = ["7d", "30d", "90d", "1y", "all"] as const;
export type BadgePeriod = (typeof BADGE_PERIODS)[number];

export const BADGE_THEMES = ["LIGHT", "DARK", "AUTO"] as const;
export type BadgeTheme = (typeof BADGE_THEMES)[number];

export const BADGE_TYPES = [
  "PROFILE_KIT",
  "PROFILE",
  "REPOSITORY",
  "PORTFOLIO_GROWTH",
  "TOP_REPOSITORIES",
  "VIEW_COUNTER",
] as const;
export type BadgeType = (typeof BADGE_TYPES)[number];

export type BadgeFormat = "STATISTICS_CARD" | "COMPACT";

export type BadgeMetric =
  | "STARS"
  | "FORKS"
  | "WATCHERS"
  | "CONTRIBUTORS"
  | "VIEWS"
  | "VISITORS"
  | "CLONES"
  | "UNIQUE_CLONERS"
  | "REPOSITORIES"
  | "PROFILE_VIEWS";

export type PortfolioGrowthMode = "TOTAL_STARS" | "STARS_GAINED_PER_DAY";

export type TopRankingMetric =
  | "STARS"
  | "FORKS"
  | "WATCHERS"
  | "CONTRIBUTORS"
  | "VIEWS"
  | "VISITORS"
  | "CLONES"
  | "UNIQUE_CLONERS"
  | "STARS_GAINED";

/** Preferred Top counts; 4/6 remain for legacy saved configs. */
export type TopCount = 3 | 4 | 5 | 6 | 10;

export type TopSelectionMode = "AUTO" | "MANUAL";

export type KitLayout = "WRAP" | "STACK";

export type CommonBadgeSettings = {
  name: string;
  theme: BadgeTheme;
  period: BadgePeriod;
  showOwner: boolean;
};

export type ProfileBadgeConfig = CommonBadgeSettings & {
  type: "PROFILE";
  format: BadgeFormat;
  metrics: BadgeMetric[];
  showChange: boolean;
  showMiniCharts: boolean;
  includeProfileViews: boolean;
};

export type RepositoryBadgeConfig = CommonBadgeSettings & {
  type: "REPOSITORY";
  repositoryId: number | null;
  format: BadgeFormat;
  metrics: BadgeMetric[];
  showChange: boolean;
  showMiniCharts: boolean;
};

export type PortfolioGrowthConfig = CommonBadgeSettings & {
  type: "PORTFOLIO_GROWTH";
  mode: PortfolioGrowthMode;
  metric: BadgeMetric;
};

export type TopRepositoriesConfig = CommonBadgeSettings & {
  type: "TOP_REPOSITORIES";
  count: TopCount;
  ranking: TopRankingMetric;
  selection: TopSelectionMode;
  repositoryIds: number[];
  showDescription: boolean;
  showLanguage: boolean;
  excludeArchived: boolean;
  excludeForks: boolean;
  showMiniCharts: boolean;
  showPortfolioTotal: boolean;
  showComparisonBars: boolean;
};

export type ViewCounterConfig = CommonBadgeSettings & {
  type: "VIEW_COUNTER";
};

export type ProfileKitBlocks = {
  compactProfile: boolean;
  repositoryTraffic: boolean;
  portfolioGrowth: boolean;
  topRepositories: boolean;
};

export type ProfileKitConfig = CommonBadgeSettings & {
  type: "PROFILE_KIT";
  blocks: ProfileKitBlocks;
  compactMetrics: BadgeMetric[];
  trafficMetrics: BadgeMetric[];
  topCount: TopCount;
  growthMode: PortfolioGrowthMode;
  layout: KitLayout;
};

export type BadgeConfig =
  | ProfileBadgeConfig
  | RepositoryBadgeConfig
  | PortfolioGrowthConfig
  | TopRepositoriesConfig
  | ViewCounterConfig
  | ProfileKitConfig;

export type BadgeRecord = {
  id: number;
  publicId: string;
  ownerId: number;
  repositoryId: number | null;
  kitId: number | null;
  name?: string | null;
  type: Exclude<BadgeType, "PROFILE_KIT">;
  theme: BadgeTheme;
  period: BadgePeriod;
  published: boolean;
  version: number;
  loadCount: number;
  clickCount: number;
  config: Exclude<BadgeConfig, ProfileKitConfig>;
  embedCode?: string;
  createdAt?: string;
  updatedAt?: string;
};

export type BadgeKitBlock = {
  badgeId: number;
  sortOrder: number;
  enabled: boolean;
  type: Exclude<BadgeType, "PROFILE_KIT">;
  publicId?: string;
};

export type BadgeKitRecord = {
  id: number;
  publicId: string;
  ownerId: number;
  name?: string | null;
  theme: BadgeTheme;
  period: BadgePeriod;
  published: boolean;
  version: number;
  config: ProfileKitConfig;
  blocks: BadgeKitBlock[];
  createdAt?: string;
  updatedAt?: string;
};

export type EmbedCodeResponse = {
  markdown: string;
  html?: string;
};

export type ClickStatPoint = {
  date: string;
  clicks: number;
  loads: number;
};

export type ClickStatsBlock = {
  badgeId: number;
  type: string;
  clicks: number;
  loads: number;
};

export type ClickStatsResponse = {
  period: BadgePeriod;
  totalClicks: number;
  totalLoads: number;
  points: ClickStatPoint[];
  blocks?: ClickStatsBlock[];
};

export type PreviewStatus = "loading" | "empty" | "partial" | "ready" | "error" | "forbidden";

export type SavedBadgeRef =
  { kind: "badge"; id: number; label: string } | { kind: "kit"; id: number; label: string };
