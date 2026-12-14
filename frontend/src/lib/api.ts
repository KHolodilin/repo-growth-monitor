function readCookie(name: string): string | undefined {
  if (typeof document === "undefined") {
    return undefined;
  }
  const prefix = `${name}=`;
  for (const part of document.cookie.split(";")) {
    const trimmed = part.trim();
    if (trimmed.startsWith(prefix)) {
      return decodeURIComponent(trimmed.slice(prefix.length));
    }
  }
  return undefined;
}

function isMutating(method: string | undefined): boolean {
  const upper = (method ?? "GET").toUpperCase();
  return upper !== "GET" && upper !== "HEAD" && upper !== "OPTIONS";
}

export class ApiError extends Error {
  status: number;

  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

function errorMessageFromBody(body: unknown, fallback: string): string {
  if (body && typeof body === "object" && "message" in body) {
    const { message } = body;
    if (typeof message === "string") {
      // Keep empty string so 401/403 can apply their status-specific defaults.
      return message;
    }
  }
  return fallback || "Request failed";
}

function isCsrfFailureMessage(message: string): boolean {
  const lower = message.toLowerCase();
  return lower.includes("csrf");
}

/** Ensures the SPA can read XSRF-TOKEN before the first mutating admin call. */
async function ensureCsrfCookie(): Promise<string | undefined> {
  const existing = readCookie("XSRF-TOKEN");
  if (existing) {
    return existing;
  }
  try {
    await fetch("/api/v1/me", { credentials: "include" });
  } catch {
    // Cookie materialization is best-effort; the following request still attempts CSRF.
  }
  return readCookie("XSRF-TOKEN");
}

async function parseErrorBody(response: Response): Promise<string> {
  let body: unknown;
  try {
    // Real Response.json() is thenable; some mocks return a plain value.
    body = await response.json();
  } catch {
    body = { message: response.statusText };
  }
  return errorMessageFromBody(body, response.statusText);
}

async function request(path: string, init?: RequestInit, allowCsrfRetry = true): Promise<Response> {
  const headers = new Headers(init?.headers);
  if (!headers.has("Content-Type") && init?.body != null) {
    headers.set("Content-Type", "application/json");
  }
  if (isMutating(init?.method)) {
    const csrf = await ensureCsrfCookie();
    if (csrf) {
      headers.set("X-XSRF-TOKEN", csrf);
    }
  }
  let response: Response;
  try {
    response = await fetch(path, {
      ...init,
      headers,
      credentials: "include",
    });
  } catch (err) {
    const detail = err instanceof Error && err.message ? err.message : "network error";
    throw new ApiError(0, `Failed to reach server (${detail})`);
  }
  if (!response.ok) {
    const message = await parseErrorBody(response);
    if (
      allowCsrfRetry &&
      response.status === 403 &&
      isMutating(init?.method) &&
      isCsrfFailureMessage(message)
    ) {
      try {
        await fetch("/api/v1/me", { credentials: "include" });
      } catch {
        // fall through to throw original CSRF error
      }
      return request(path, init, false);
    }
    if (response.status === 401) {
      throw new ApiError(401, message || "Sign in required");
    }
    if (response.status === 403) {
      throw new ApiError(403, message || "Admin role required");
    }
    const detail = message.trim() || `Request failed (${response.status})`;
    throw new ApiError(response.status, detail);
  }
  return response;
}

export async function api<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await request(path, init);
  if (response.status === 204) {
    return undefined as T;
  }
  const text = await response.text();
  return text ? (JSON.parse(text) as T) : (undefined as T);
}

/** Non-JSON body helper for SVG previews (do not JSON.parse). */
export async function apiSvg(path: string, init?: RequestInit): Promise<string> {
  const response = await request(path, init);
  return response.text();
}

export type Owner = {
  id: number;
  githubId: number;
  login: string;
  ownerType: string;
  avatarUrl?: string;
  htmlUrl?: string;
};

export type RepositoryModules = {
  dashboard: boolean;
  traffic: boolean;
  stats: boolean;
  search: boolean;
  topics: boolean;
  growthEvents: boolean;
};

export type Repository = {
  id: number;
  githubId: number;
  name: string;
  fullName: string;
  description?: string;
  visibility: string;
  defaultBranch?: string;
  language?: string;
  fork: boolean;
  archived: boolean;
  stars: number;
  watchers?: number | null;
  forks: number;
  openIssues: number;
  trackingEnabled: boolean;
  accessible?: boolean;
  trafficPermissionMissing?: boolean;
  githubCreatedAt?: string;
  githubUpdatedAt?: string;
  lastCommitAt?: string;
  githubUrl?: string;
  owner: Owner;
  contributors: number;
  activityStatus?: "ACTIVE" | "LOW_ACTIVITY" | "INACTIVE" | "ARCHIVED" | "UNKNOWN" | null;
  lastActivityAt?: string | null;
  topics?: string[];
  health?: RepositoryHealth;
  modules?: RepositoryModules;
};

export type HealthCheckItem = {
  label: string;
  passed: boolean;
};

export type RepositoryHealth = {
  discoverability: HealthCheckItem[];
  communityStandards: HealthCheckItem[];
};

export type TrafficCoverage = { observedDays: number; expectedDays: number };
export type TrafficMetric = {
  value: number | null;
  growthPercent: number | null;
  coverage?: TrafficCoverage | null;
  previousCoverage?: TrafficCoverage | null;
};

export type Dashboard = {
  period: string;
  from: string;
  to: string;
  lastSyncAt: string | null;
  state: "NO_REPOSITORIES" | "FIRST_COLLECTION" | "READY";
  partialData: { present: boolean; message: string } | null;
  collectionWarning: { partialRepositories: number; message: string } | null;
  activeCollection: { status: string; successfulJobs: number; plannedJobs: number } | null;
  summary: {
    repositories: number;
    views: TrafficMetric;
    visitors: TrafficMetric;
    uniqueCloners: TrafficMetric;
    stars: { total: number; change: number | null };
  };
  traffic: {
    date: string;
    views: number | null;
    visitors: number | null;
    clones: number | null;
    uniqueCloners?: number | null;
    viewsLeaders?: { fullName: string; value: number }[] | null;
    visitorsLeaders?: { fullName: string; value: number }[] | null;
    clonesLeaders?: { fullName: string; value: number }[] | null;
    missingRepositories?: number;
  }[];
  repositories: {
    id: number;
    fullName: string;
    visitors: number | null;
    views: number | null;
    clones: number | null;
    stars: number;
    forks: number;
    growthPercent: number | null;
    collectionStatus: string | null;
    jobs: { jobType: string; status: string; errorMessage?: string | null }[];
    archived: boolean;
    activityAt?: string | null;
    activityStatus?: "ACTIVE" | "LOW_ACTIVITY" | "INACTIVE" | "ARCHIVED" | "UNKNOWN" | null;
    discoverabilityPassed: number | null;
    discoverabilityTotal?: number | null;
    accessible?: boolean;
    trafficPermissionMissing?: boolean;
    trafficNotice?: TrafficNotice | null;
  }[];
  highlights?: {
    rankRise: RankHighlight | null;
    rankDrop: RankHighlight | null;
    events: EventHighlight | null;
    visitors: VisitorHighlight | null;
  } | null;
  stats: {
    totals: {
      stars: StatsMetricTotal;
      forks: StatsMetricTotal;
      watchers: StatsMetricTotal;
      contributors: StatsMetricTotal;
    };
    points: StatsHistoryPoint[];
  };
};

export type RankHighlight = {
  repositoryId: number | string;
  fullName: string;
  queryName: string;
  fromRank: number;
  toRank: number;
};

export type EventHighlight = {
  count: number;
  repositoryId: number | string;
  fullName: string;
  repositoryNames: string[];
};

export type VisitorHighlight = {
  repositoryId: number | string;
  fullName: string;
  growthPercent: number;
};

export type TrafficNotice = {
  reason: "GITHUB_DATA_MISSING" | "COLLECTION_NOT_EXECUTED" | "COLLECTION_FAILED" | "MISSING_DAY";
  date: string;
  lastTrafficDate?: string | null;
};

export type TrafficPoint = {
  date: string;
  views: number | null;
  uniqueVisitors: number | null;
  clones: number | null;
  uniqueCloners: number | null;
};

export type CollectionJob = {
  jobType: string;
  status: string;
  errorMessage?: string;
  startedAt?: string;
  completedAt?: string;
};

export type CollectionRun = {
  id: number;
  repositoryId: number;
  businessDate: string;
  status: string;
  plannedJobs: number;
  successfulJobs: number;
  failedJobs: number;
  createdAt?: string;
  completedAt?: string;
  jobs: CollectionJob[];
};

export type SnapshotKind = "REFERRERS" | "PATHS";

export type SnapshotHistoryCell = {
  date: string;
  visitors: number | null;
  views: number | null;
  visitorsDelta: number | null;
  viewsDelta: number | null;
  firstSeen: boolean;
};

export type SnapshotHistoryRow = {
  key: string;
  title?: string;
  cells: SnapshotHistoryCell[];
};

export type SnapshotHistory = {
  repositoryId: number | string;
  kind: SnapshotKind;
  days: number;
  from: string;
  to: string;
  dates: string[];
  rows: SnapshotHistoryRow[];
};

export type StatsHistoryPoint = {
  date: string;
  stars: number | null;
  forks: number | null;
  watchers: number | null;
  contributors: number | null;
  starsLeaders?: { fullName: string; value: number }[] | null;
  forksLeaders?: { fullName: string; value: number }[] | null;
  watchersLeaders?: { fullName: string; value: number }[] | null;
  contributorsLeaders?: { fullName: string; value: number }[] | null;
  missingRepositories?: number;
};

export type StatsMetricTotal = {
  value: number | null;
  absoluteChange: number | null;
  growthPercent: number | null;
  /** False when Unique Contributors is an observed-only union across incomplete tip login sets. */
  complete?: boolean | null;
};

export type RepositoryStatsHistory = {
  repositoryId: number;
  period: string;
  totals: {
    stars: StatsMetricTotal;
    forks: StatsMetricTotal;
    watchers: StatsMetricTotal;
    contributors: StatsMetricTotal;
  };
  points: StatsHistoryPoint[];
};

export type RepositoryTraffic = {
  repository: Repository;
  owner: Owner;
  period: string;
  totals: {
    views: TrafficMetric;
    uniqueVisitors: TrafficMetric;
    clones: TrafficMetric;
    uniqueCloners: TrafficMetric;
  };
  traffic: TrafficPoint[];
  referrers: { referrer: string; views: number; uniqueVisitors: number }[];
  referrerSnapshotAt?: string;
  paths: PathSnapshotRow[];
  pathSnapshotAt?: string;
  lastCollection?: CollectionRun;
  trafficGap?: TrafficNotice | null;
};

export type PathSnapshotRow = {
  path: string;
  title?: string;
  views: number;
  uniqueVisitors: number;
  servicePath: boolean;
};

export type SearchQuery = {
  id: number;
  repositoryId: number;
  name: string;
  query: string;
  enabled: boolean;
  resultLimit: number;
};

export type QueryRankChange = {
  kind: "NONE" | "UNCHANGED" | "IMPROVED" | "DECLINED" | "ENTERED" | "EXITED";
  amount: number;
  rank: number | null;
};

export type SearchHistory = {
  query: SearchQuery;
  currentRank: number | null;
  change: QueryRankChange;
  change7d: number | null;
  change30d: number | null;
  bestRank: number | null;
  /** GitHub sort used for Current/Best Rank and chart points (`stars` or `best_match`). */
  sortMode?: string | null;
  points: { date: string; position: number | null; searchRunId: number }[];
  lastChecked?: string | null;
  searchStatus?: string | null;
  enrichmentStatus?: string | null;
  totalResults?: number | null;
  /** Days the planner never queued a run. They cannot be backfilled, GitHub only serves today. */
  missedDates: string[];
};

export type GrowthEvent = {
  id: number | string;
  repositoryId: number | string;
  eventAt: string;
  category: string;
  type: string;
  title: string;
  description?: string;
  url?: string;
  source: "GITHUB" | "MANUAL" | "SYSTEM" | (string & {});
  externalId?: string;
  createdAt?: string;
  updatedAt?: string;
};

export type GrowthEventSetting = {
  repositoryId: number;
  eventType: string;
  enabled: boolean;
};

export type ManualGrowthEventRequest = {
  type: string;
  eventAt: string;
  title: string;
  url?: string;
  description?: string;
};

export type TopicWatch = {
  id: number;
  repositoryId: number;
  topic: string;
  language?: string | null;
  sort: string;
  sortOrder: string;
  enabled: boolean;
  resultLimit: number;
};

export type TopicHistory = {
  watch: TopicWatch;
  currentRank: number | null;
  change: QueryRankChange;
  change7d: number | null;
  change30d: number | null;
  bestRank: number | null;
  points: { date: string; position: number | null; topicRunId: number }[];
  lastChecked?: string | null;
  searchStatus?: string | null;
  totalResults?: number | null;
  missedDates: string[];
};

export type TopicRunResults = {
  run: {
    id: number;
    businessDate: string;
    totalCount: number | null;
    trackedRepositoryPosition: number | null;
    status: string;
    completedAt?: string | null;
  };
  watch: TopicWatch;
  rows: {
    result: {
      position: number;
      githubRepositoryId: number;
      fullName: string;
      owner: string;
      stars: number;
      watchers: number;
      forks: number;
      language?: string;
      description?: string;
      htmlUrl?: string;
    };
    positionDelta: number | null;
  }[];
};

export type SearchSnapshotPoint = {
  date: string;
  position: number;
  stars: number;
  forks: number;
};

export type SearchSnapshotSeries = {
  githubRepositoryId: number;
  fullName: string;
  points: SearchSnapshotPoint[];
};

export type SearchSeries = {
  series: SearchSnapshotSeries[];
};

export type CompetitorCard = {
  githubRepositoryId: number;
  fullName: string;
  description: string | null;
  htmlUrl: string;
  topics: string[];
  discoverability: { label: string; passed: boolean }[];
  points: { date: string; stars: number | null; forks: number | null }[];
};

export type SearchRunResults = {
  run: {
    id: number;
    businessDate: string;
    totalCount: number | null;
    trackedRepositoryPosition: number | null;
    status: string;
    enrichmentStatus?: string | null;
    completedAt?: string | null;
  };
  query: SearchQuery;
  rows: {
    result: {
      position: number;
      githubRepositoryId: number;
      fullName: string;
      owner: string;
      stars: number;
      watchers: number;
      forks: number;
      contributors: number;
      language?: string;
      description?: string;
      htmlUrl?: string;
      activityAt?: string | null;
      activityStatus?: "ACTIVE" | "LOW_ACTIVITY" | "INACTIVE" | "UNKNOWN" | null;
      metadataUpdatedAt?: string | null;
    };
    positionDelta: number | null;
  }[];
};
