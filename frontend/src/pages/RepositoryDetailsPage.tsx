import { useChartVisibility } from "../lib/chartVisibility";
import { WatchListCards } from "../components/WatchListCards";
import { useIsMobileChart } from "../lib/useMediaQuery";
import { NavigationButton } from "../components/NavigationButton";
import {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
  type Dispatch,
  type SetStateAction,
} from "react";
import { Link, useLocation, useOutletContext, useParams, useSearchParams } from "react-router-dom";
import {
  Check,
  Circle,
  CircleCheck,
  Clock3,
  Code2,
  ExternalLink,
  Eye,
  GitBranch,
  GitFork,
  Info,
  LockKeyhole,
  Package,
  RefreshCw,
  Search,
  Star,
  Tag,
  UserRound,
  UsersRound,
  type LucideIcon,
} from "lucide-react";
import {
  api,
  type CollectionJob,
  type CollectionRun,
  type Repository,
  type RepositoryHealth,
  type RepositoryModules,
  type RepositoryTraffic,
  type SearchHistory,
  type TopicHistory,
} from "../lib/api";
import { collectionFailureReason, JOB_LABELS } from "../lib/collectProgress";
import { useDashboardView } from "../lib/dashboardView";
import { loadGitHubAccess, type TokenState } from "../lib/githubAccess";
import { useMutationAccess } from "../lib/mutationAccess";
import {
  cn,
  formatChartAxisDate,
  formatDelta,
  formatNumber,
  formatQueryRankChange,
  formatRank,
  formatSyncTime,
  growthClass,
} from "../lib/utils";
import { seriesStyle, prepareSeriesStyles } from "../lib/seriesStyle";
import { useRepositoryCard } from "../lib/useRepositoryCard";
import { useRepositoryGrowthEvents } from "../lib/useRepositoryGrowthEvents";
import { useRepositorySearch } from "../lib/useRepositorySearch";
import { useRepositoryTopics } from "../lib/useRepositoryTopics";
import { useRepositoryTraffic } from "../lib/useRepositoryTraffic";
import { SeriesSwatch } from "../components/SeriesSwatch";
import { datesFromHistory, rankHistoryOption } from "../lib/rankChart";
import type { RunAllMenuAction } from "../components/Layout";
import { Button, Card, Skeleton } from "../components/ui";
import { PageBreadcrumb } from "../components/PageBreadcrumb";
import { RepositoryAccessNote } from "../components/RepositoryAccessNote";
import { PERIODS, PeriodSelector, usePeriod, type Period } from "../components/PeriodSelector";
import { TrafficKpiCard } from "../components/TrafficKpiCard";
import { ChartCard } from "../components/ChartDownloadMenu";
import { ChartModePlot } from "../components/PersistentECharts";
import { RepositoryStatsPanel } from "../components/RepositoryStatsPanel";
import { SnapshotCards } from "../components/SnapshotCards";
import {
  canShowGrowthEventsList,
  GrowthEventsPanel,
  GrowthEventsStatus,
} from "../components/GrowthEventsPanel";
import { GrowthEventSettingsCard } from "../components/GrowthEventSettingsCard";
import {
  pruneChartSelection,
  repoSearchChartId,
  repoTopicsChartId,
  repoTrafficChartId,
  REPO_TRAFFIC_SERIES,
} from "../lib/chartLegend";
import {
  resolveSearchQuerySelection,
  writeSearchQuerySelection,
} from "../lib/searchQuerySelection";
import { SearchVisibilityKpis } from "../components/SearchVisibilityKpis";
import { TopicVisibilityKpis } from "../components/TopicVisibilityKpis";
import { resolveTopicSelection, writeTopicSelection } from "../lib/topicSelection";
import {
  readTopicScope,
  resolveVisibleScope,
  writeTopicScope,
  type TopicScope,
} from "../lib/topicScope";
import { trafficChartOption } from "../lib/trafficChart";
import { repositoryGapText, trafficJobWarning } from "../lib/trafficGap";
import { useServicePaths } from "../lib/servicePathPrefs";
import { QUERY_SORT_KEYS, compareQueryRows, sortTopicHistories } from "../lib/querySort";
import { useTableSort } from "../lib/tableSortPrefs";
import { ownerPath, repoHref, repoPath } from "../lib/repoPaths";
import { resolveRepository } from "../lib/resolveRepository";

type Tab = "overview" | "traffic" | "stats" | "search" | "topics" | "growth-events";

const TAB_LABEL: Record<Tab, string> = {
  traffic: "Traffic",
  stats: "Stats",
  search: "Search Visibility",
  topics: "Topics Visibility",
  overview: "Overview",
  "growth-events": "Growth Events",
};

function parseTab(tabParam: string | null): Tab {
  if (
    tabParam === "overview" ||
    tabParam === "stats" ||
    tabParam === "search" ||
    tabParam === "topics" ||
    tabParam === "growth-events"
  ) {
    return tabParam;
  }
  if (tabParam === "events" || tabParam === "settings") {
    return "growth-events";
  }
  return "traffic";
}

const ALL_REPOSITORY_MODULES: RepositoryModules = {
  dashboard: true,
  traffic: true,
  stats: true,
  search: true,
  topics: true,
  growthEvents: true,
};

function repositoryModules(repository: Repository | null): RepositoryModules {
  return repository?.modules ?? ALL_REPOSITORY_MODULES;
}

function tabAllowed(tab: Tab, modules: RepositoryModules) {
  if (tab === "overview") return true;
  if (tab === "growth-events") return modules.growthEvents;
  return modules[tab];
}

/** Shared loading/error chrome for isolated repository detail sections. */
function DetailSectionStatus({
  loading,
  error,
  hasData,
  loadingLabel,
  onRetry,
}: {
  loading: boolean;
  error: string | null;
  hasData: boolean;
  loadingLabel: string;
  onRetry: () => void;
}) {
  if (loading && !hasData && !error) {
    return (
      <p role="status" className="text-sm text-muted-foreground">
        {loadingLabel}
      </p>
    );
  }
  if (!error) {
    return null;
  }
  return (
    <div className="flex flex-wrap items-center gap-3 text-sm">
      <p role="alert" className="text-red-600">
        {error}
      </p>
      <Button
        type="button"
        className="bg-muted text-foreground"
        disabled={loading}
        onClick={onRetry}
      >
        Try again
      </Button>
    </div>
  );
}

function canShowLoadedSection(loading: boolean, error: string | null, hasData: boolean) {
  return hasData || (!loading && !error);
}

export function RepositoryDetailsPage() {
  const { id: idParam, owner = "", repository: repositoryName = "" } = useParams();
  const location = useLocation();
  const outlet = useOutletContext<{
    setRunAll?: Dispatch<SetStateAction<RunAllMenuAction | null>>;
  } | null>();
  const setRunAll = outlet?.setRunAll;
  const [searchParams, setSearchParams] = useSearchParams();
  const { allowMutations } = useMutationAccess();
  const tabParam = searchParams.get("tab");
  const tab = parseTab(tabParam);
  const periodParam = searchParams.get("period");
  const scopeQuery = searchParams.get("scope");
  const resolveKey = idParam ?? `${owner}/${repositoryName}`;
  const [seenResolveKey, setSeenResolveKey] = useState(resolveKey);
  const [resolvedId, setResolvedId] = useState<string | undefined>(idParam);
  const [resolveError, setResolveError] = useState<string | null>(null);
  const id = resolvedId ?? idParam;
  const [period, setPeriod] = usePeriod(id);

  useEffect(() => {
    if (
      periodParam &&
      (PERIODS as readonly string[]).includes(periodParam) &&
      periodParam !== period
    ) {
      setPeriod(periodParam as Period);
    }
  }, [periodParam, id, period, setPeriod]);
  const { showServicePaths, setShowServicePaths } = useServicePaths(id);
  const {
    repository: repo,
    error: repoError,
    loading: repoLoading,
    reload: reloadRepo,
  } = useRepositoryCard(id);
  const modules = repositoryModules(repo);
  const cardReady = Boolean(repo && id && String(repo.id) === id);
  const {
    traffic,
    error: trafficError,
    loading: trafficLoading,
    reload: reloadTraffic,
  } = useRepositoryTraffic(id, period, showServicePaths, cardReady && modules.traffic);
  const {
    visibility,
    error: searchError,
    loading: searchLoading,
    reload: reloadSearch,
  } = useRepositorySearch(id, cardReady && modules.search);
  const {
    plainTopics,
    languageTopics,
    error: topicsError,
    loading: topicsLoading,
    reload: reloadTopics,
  } = useRepositoryTopics(id, cardReady && modules.topics);
  const repoBase = repo
    ? repoPath(repo.owner.login, repo.name)
    : owner && repositoryName
      ? repoPath(owner, repositoryName)
      : "";
  const storedScope = readTopicScope(Number(id ?? 0));
  const scope: TopicScope =
    tab === "topics"
      ? resolveVisibleScope(scopeQuery, storedScope, Boolean(repo?.language))
      : "all";

  if (resolveKey !== seenResolveKey) {
    setSeenResolveKey(resolveKey);
    if (idParam) {
      setResolvedId(idParam);
      setResolveError(null);
    } else {
      setResolvedId(undefined);
      setResolveError(null);
    }
  }

  useEffect(() => {
    if (idParam) {
      return;
    }
    let cancelled = false;
    resolveRepository(owner, repositoryName)
      .then((matched) => {
        if (!cancelled) {
          setResolvedId(String(matched.id));
        }
      })
      .catch((err: Error) => {
        if (!cancelled) {
          setResolveError(err.message);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [idParam, owner, repositoryName]);
  const topicsVisibility = scope === "language" ? languageTopics : plainTopics;
  const knownTopics = [...plainTopics, ...languageTopics].filter(
    (item, index, list) =>
      list.findIndex((other) => other.watch.topic === item.watch.topic) === index,
  );
  const [queryText, setQueryText] = useState("");
  const [queryError, setQueryError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [tokenState, setTokenState] = useState<TokenState | null>(null);

  useEffect(() => {
    if (repo?.accessible !== false && !repo?.trafficPermissionMissing) {
      return;
    }
    let cancelled = false;
    void loadGitHubAccess().then((next) => {
      if (!cancelled) {
        setTokenState(next.tokenState);
      }
    });
    return () => {
      cancelled = true;
    };
  }, [repo?.accessible, repo?.trafficPermissionMissing]);
  const [trafficSeries, setTrafficSeries] = useState("Visitors");
  const [statsSeries, setStatsSeries] = useState("Stars");
  const [runningQueryId, setRunningQueryId] = useState<number | null>(null);
  const [runningAll, setRunningAll] = useState(false);
  const [healthScrollRequest, setHealthScrollRequest] = useState(0);
  const lastHandledHealthScroll = useRef(0);
  const scopeIntent = useRef<{ repositoryId: string; scope: TopicScope } | null>(null);
  const [scopeChoice, setScopeChoice] = useState(0);

  function setTab(next: Tab) {
    if (next === "traffic") {
      setSearchParams({}, { replace: true });
      return;
    }
    if (next === "topics") {
      const nextScope = resolveVisibleScope(
        null,
        readTopicScope(Number(id)),
        Boolean(repo?.language),
      );
      setSearchParams(
        nextScope === "language" ? { tab: "topics", scope: "language" } : { tab: "topics" },
        { replace: true },
      );
      return;
    }
    setSearchParams({ tab: next }, { replace: true });
  }

  useEffect(() => {
    if (repo && !tabAllowed(tab, modules)) {
      setSearchParams({ tab: "overview" }, { replace: true });
    }
  }, [modules, repo, setSearchParams, tab]);

  function setScope(next: TopicScope) {
    if (!id) {
      return;
    }
    scopeIntent.current = { repositoryId: id, scope: next };
    writeTopicScope(Number(id), next);
    setScopeChoice((value) => value + 1);
  }

  useEffect(() => {
    if (scopeIntent.current && scopeIntent.current.repositoryId !== id) {
      scopeIntent.current = null;
    }
  }, [id]);

  useEffect(() => {
    if (tab !== "topics" || !repo || !id || String(repo.id) !== id) {
      return;
    }
    const hasLanguage = Boolean(repo.language);
    if (scopeIntent.current && scopeIntent.current.repositoryId === id) {
      const desired = scopeIntent.current.scope;
      scopeIntent.current = null;
      writeTopicScope(repo.id, desired);
      const shown: TopicScope = scopeQuery === "language" ? "language" : "all";
      if (shown !== desired) {
        setSearchParams(
          desired === "language" ? { tab: "topics", scope: "language" } : { tab: "topics" },
          { replace: true },
        );
      }
      return;
    }
    if (scopeQuery != null) {
      const next: TopicScope = scopeQuery === "language" && hasLanguage ? "language" : "all";
      writeTopicScope(repo.id, next);
      if (next === "all") {
        setSearchParams({ tab: "topics" }, { replace: true });
      }
      return;
    }
    const stored = readTopicScope(repo.id);
    if (stored === "language" && hasLanguage) {
      setSearchParams({ tab: "topics", scope: "language" }, { replace: true });
    } else if (stored === "language") {
      writeTopicScope(repo.id, "all");
    }
  }, [tab, repo, id, scopeQuery, setSearchParams, scopeChoice]);

  const reloadAll = useCallback(() => {
    void reloadRepo();
    if (cardReady && modules.traffic) {
      void reloadTraffic();
    }
    if (cardReady && modules.search) {
      void reloadSearch();
    }
    if (cardReady && modules.topics) {
      void reloadTopics();
    }
  }, [
    cardReady,
    modules.search,
    modules.topics,
    modules.traffic,
    reloadRepo,
    reloadSearch,
    reloadTopics,
    reloadTraffic,
  ]);

  useEffect(() => {
    function onCollected() {
      reloadAll();
    }
    window.addEventListener("repos-collected", onCollected);
    return () => window.removeEventListener("repos-collected", onCollected);
  }, [reloadAll]);

  useEffect(() => {
    const fromQuery = searchParams.get("focus") === "health";
    const fromClick = healthScrollRequest !== lastHandledHealthScroll.current;
    if (repoLoading || tab !== "overview" || (!fromQuery && !fromClick)) {
      return;
    }
    document.getElementById("repository-health")?.scrollIntoView({ block: "start" });
    lastHandledHealthScroll.current = healthScrollRequest;
  }, [healthScrollRequest, tab, repoLoading, searchParams]);

  const [seenLoadId, setSeenLoadId] = useState(id);
  if (id !== seenLoadId) {
    setSeenLoadId(id);
    setActionError(null);
    setQueryError(null);
  }

  const runStatus = traffic?.lastCollection?.status;
  const runActive = runStatus === "RUNNING" || runStatus === "PLANNED";
  const searchActive = visibility.some((item) => {
    const status = item.searchStatus;
    return status === "RUNNING" || status === "READY" || status === "RETRY";
  });
  const topicsActive = knownTopics.some((item) => {
    const status = item.searchStatus;
    return status === "RUNNING" || status === "READY" || status === "RETRY";
  });
  // Clear local run flags when the server leaves a busy search/topics state (replaces the
  // previous sync setState-in-effect). Do not clear merely because the server is idle —
  // local Running... must remain until the first busy observation finishes.
  const serverSearchBusy = searchActive || topicsActive;
  const [wasServerSearchBusy, setWasServerSearchBusy] = useState(serverSearchBusy);
  if (serverSearchBusy !== wasServerSearchBusy) {
    setWasServerSearchBusy(serverSearchBusy);
    if (!serverSearchBusy) {
      setRunningQueryId(null);
      setRunningAll(false);
    }
  }

  useEffect(() => {
    if (!runActive && !searchActive && !topicsActive) {
      return;
    }
    const timer = window.setInterval(() => {
      if (runActive) {
        void reloadTraffic().catch(() => undefined);
      }
      if (searchActive) {
        void reloadSearch().catch(() => undefined);
      }
      if (topicsActive) {
        void reloadTopics().catch(() => undefined);
      }
    }, 2500);
    return () => window.clearInterval(timer);
  }, [runActive, searchActive, topicsActive, reloadTraffic, reloadSearch, reloadTopics]);

  async function createQuery() {
    if (!allowMutations || !id) {
      return;
    }
    const query = normalizeSearchQuery(queryText);
    if (!query) {
      return;
    }
    if (visibility.some((item) => normalizeSearchQuery(item.query.query) === query)) {
      setQueryError("This search query is already tracked for the repository");
      return;
    }
    try {
      await api(`/api/v1/repositories/${id}/search-queries`, {
        method: "POST",
        body: JSON.stringify({ name: query, query, enabled: true, resultLimit: 50 }),
      });
      setQueryText("");
      setQueryError(null);
      await reloadSearch();
    } catch (err) {
      setQueryError((err as Error).message);
    }
  }

  async function runQuery(queryId: number) {
    if (!allowMutations || runningQueryId != null || runningAll || searchActive) {
      return;
    }
    setRunningQueryId(queryId);
    try {
      await api(`/api/v1/search-queries/${queryId}/run`, { method: "POST" });
      await reloadSearch();
    } finally {
      setRunningQueryId(null);
    }
  }

  const runAllQueries = useCallback(async () => {
    if (
      !allowMutations ||
      !id ||
      runningQueryId != null ||
      runningAll ||
      searchActive ||
      visibility.length === 0
    ) {
      return;
    }
    setRunningAll(true);
    try {
      await api(`/api/v1/repositories/${id}/search-queries/run`, { method: "POST" });
      await reloadSearch();
    } catch (err) {
      setQueryError((err as Error).message);
    } finally {
      setRunningAll(false);
    }
  }, [
    allowMutations,
    id,
    runningQueryId,
    runningAll,
    searchActive,
    visibility.length,
    reloadSearch,
  ]);

  async function runTopicWatch(watchId: number) {
    if (!allowMutations || runningQueryId != null || runningAll || topicsActive) {
      return;
    }
    setRunningQueryId(watchId);
    try {
      await api(`/api/v1/topic-watches/${watchId}/run`, { method: "POST" });
      await reloadTopics();
    } finally {
      setRunningQueryId(null);
    }
  }

  const runAllTopics = useCallback(async () => {
    if (
      !allowMutations ||
      !id ||
      runningQueryId != null ||
      runningAll ||
      topicsActive ||
      topicsVisibility.length === 0
    ) {
      return;
    }
    setRunningAll(true);
    setActionError(null);
    try {
      await api(`/api/v1/repositories/${id}/topic-watches/run?scope=${scope}`, {
        method: "POST",
      });
      await reloadTopics();
    } catch (err) {
      setActionError((err as Error).message);
    } finally {
      setRunningAll(false);
    }
  }, [
    allowMutations,
    id,
    runningQueryId,
    runningAll,
    topicsActive,
    topicsVisibility.length,
    scope,
    reloadTopics,
  ]);

  useEffect(() => {
    if (!setRunAll) return;
    const sectionBlocked =
      tab === "search"
        ? Boolean(searchError) || searchLoading
        : Boolean(topicsError) || topicsLoading || Boolean(actionError);
    if (
      !allowMutations ||
      repoLoading ||
      sectionBlocked ||
      String(repo?.id) !== id ||
      (tab !== "search" && tab !== "topics")
    ) {
      setRunAll(null);
      return;
    }
    const busy =
      runningAll || runningQueryId != null || (tab === "search" ? searchActive : topicsActive);
    setRunAll({
      locationKey: location.key,
      label: busy ? "Running..." : "Run all",
      disabled: busy || (tab === "search" ? visibility.length : topicsVisibility.length) === 0,
      onRun: () => void (tab === "search" ? runAllQueries() : runAllTopics()),
    });
    return () => setRunAll(null);
  }, [
    setRunAll,
    allowMutations,
    repoLoading,
    searchError,
    searchLoading,
    topicsError,
    topicsLoading,
    actionError,
    repo?.id,
    id,
    tab,
    location.key,
    runningAll,
    runningQueryId,
    searchActive,
    topicsActive,
    visibility.length,
    topicsVisibility.length,
    runAllQueries,
    runAllTopics,
  ]);

  async function deleteQuery(queryId: number) {
    if (!allowMutations || !id) {
      return;
    }
    try {
      await api(`/api/v1/search-queries/${queryId}`, { method: "DELETE" });
      pruneChartSelection(
        repoSearchChartId(id),
        visibility.filter((item) => item.query.id !== queryId).map((item) => String(item.query.id)),
      );
      await reloadSearch();
    } catch (err) {
      setActionError((err as Error).message);
    }
  }

  if (resolveError) {
    return <p className="text-red-600">{resolveError}</p>;
  }
  if (!repo) {
    if (repoError) {
      return <p className="text-red-600">{repoError}</p>;
    }
    return (
      <div className="space-y-4">
        <div className="space-y-3">
          <Skeleton className="h-4 w-72" />
          <div className="flex items-center justify-between gap-4 border-b pb-3">
            <Skeleton className="h-4 w-64" />
            <Skeleton className="h-4 w-28" />
          </div>
        </div>
        <div className="grid gap-4 md:grid-cols-2">
          <Skeleton className="h-64" />
          <Skeleton className="h-64" />
        </div>
      </div>
    );
  }

  return (
    <div className="space-y-4">
      <header>
        <PageBreadcrumb
          items={[
            { label: "Home", to: "/" },
            { label: repo.owner.login, to: ownerPath(repo.owner.login) },
            {
              label: repo.name,
              ...(allowMutations
                ? {
                    repoSwitcher: {
                      currentId: repo.id,
                      description: repo.description,
                      hrefFor: (next: typeof repo) => {
                        // Never carry topic scope (or other query) across repositories.
                        if (tab === "traffic") {
                          return repoPath(next.owner.login, next.name);
                        }
                        if (tab === "topics") {
                          return `${repoPath(next.owner.login, next.name)}?tab=topics`;
                        }
                        return repoHref(next.owner.login, next.name, tab);
                      },
                    },
                  }
                : {}),
            },
            { label: TAB_LABEL[tab] },
          ]}
        />
        <RepositoryAccessNote
          accessible={repo.accessible}
          trafficPermissionMissing={repo.trafficPermissionMissing}
          tokenState={tokenState}
        />
        <div className="mt-3 hidden flex-wrap items-center gap-x-4 gap-y-2 border-b pb-3 text-sm text-muted-foreground md:flex">
          {modules.stats && (
            <>
              <span className="inline-flex items-center gap-1">
                <StarIcon />
                {formatNumber(repo.stars)} stars
              </span>
              <span className="inline-flex items-center gap-1">
                <ForkIcon />
                {formatNumber(repo.forks)} forks
              </span>
              <span className="inline-flex items-center gap-1">
                <WatchIcon />
                {formatNumber(repo.watchers)} watchers
              </span>
              <span className="inline-flex items-center gap-1">
                <ContributorsIcon />
                {formatNumber(repo.contributors)} contributors
              </span>
            </>
          )}
          {repo.health && (
            <>
              <div className="flex items-center gap-4">
                <StatDivider />
                <HealthScoreLink
                  title="Discoverability"
                  items={repo.health.discoverability}
                  onClick={() => {
                    setHealthScrollRequest((value) => value + 1);
                    setTab("overview");
                  }}
                />
              </div>
              <div className="flex items-center gap-4">
                <StatDivider />
                <HealthScoreLink
                  title="Community Standards"
                  items={repo.health.communityStandards}
                  onClick={() => {
                    setHealthScrollRequest((value) => value + 1);
                    setTab("overview");
                  }}
                />
              </div>
            </>
          )}
          <div className="ml-auto flex items-center gap-4">
            <StatDivider />
            <a
              className="inline-flex items-center gap-1 text-primary underline"
              href={`${repo.githubUrl ?? `https://github.com/${repo.fullName}`}/graphs/traffic`}
              target="_blank"
              rel="noreferrer"
            >
              <ExternalLink className="h-4 w-4 shrink-0" aria-hidden="true" />
              GitHub Traffic
            </a>
          </div>
        </div>
      </header>
      <div className="flex min-w-0 flex-col gap-3 md:flex-row md:flex-wrap md:items-center md:justify-between">
        <div className="grid w-full min-w-0 grid-cols-3 rounded-lg border bg-muted p-1 md:inline-flex md:w-auto">
          {(
            [
              ["traffic", "Traffic"],
              ["stats", "Stats"],
              ["search", "Search Visibility"],
              ["topics", "Topics Visibility"],
              ["overview", "Overview"],
              ["growth-events", "Growth Events"],
            ] as const
          )
            .filter(([key]) => tabAllowed(key, modules))
            .map(([key, label]) => (
              <NavigationButton
                key={key}
                label={label}
                mobileLabel={
                  key === "search"
                    ? "Search"
                    : key === "topics"
                      ? "Topics"
                      : key === "growth-events"
                        ? "Events"
                        : label
                }
                aria-pressed={tab === key}
                type="button"
                className={cn(
                  "min-h-11 px-1 md:min-h-0 md:px-3",
                  tab === key
                    ? "bg-card text-foreground shadow-xs"
                    : "text-muted-foreground hover:text-foreground",
                )}
                onClick={() => setTab(key)}
              />
            ))}
        </div>
        {(tab === "traffic" ||
          tab === "stats" ||
          tab === "search" ||
          tab === "topics" ||
          tab === "growth-events") && (
          <div className="flex min-w-0 flex-col gap-3 md:flex-row md:items-center md:gap-2">
            {tab === "topics" && repo.language && (
              <div className="inline-flex w-fit max-w-full min-w-0 self-start items-center rounded-lg border bg-muted p-1">
                {(["all", "language"] as const).map((key) => (
                  <NavigationButton
                    key={key}
                    label={key === "all" ? "All" : repo.language!}
                    truncate={key === "language"}
                    aria-pressed={scope === key}
                    type="button"
                    className={cn(
                      "min-h-11 md:min-h-0",
                      key === "language" ? "max-w-[min(16rem,65vw)]" : "shrink-0",
                      scope === key
                        ? "bg-card text-foreground shadow-xs"
                        : "text-muted-foreground hover:text-foreground",
                    )}
                    onClick={() => setScope(key)}
                  />
                ))}
              </div>
            )}
            <PeriodSelector fitMobile period={period} onPeriod={setPeriod} />
          </div>
        )}
      </div>
      {(repoError || actionError) && (
        <p className="text-red-600">{repoError ?? actionError}</p>
      )}
      {tab === "overview" && (
        <Overview
          repo={repo}
          lastCollection={traffic?.lastCollection}
          trafficGap={traffic?.trafficGap}
          showStats={modules.stats}
          showCollectionStatus={modules.traffic}
        />
      )}
      {tab === "growth-events" && modules.growthEvents && (
        <GrowthEventsTab repositoryId={repo.id} period={period} />
      )}
      {tab === "traffic" && modules.traffic && (
        <div className="space-y-3">
          <DetailSectionStatus
            loading={trafficLoading}
            error={trafficError}
            hasData={Boolean(traffic)}
            loadingLabel="Loading traffic…"
            onRetry={() => {
              void reloadTraffic();
            }}
          />
          {traffic ? (
            <TrafficPanel
              selectedMobileSeries={trafficSeries}
              onMobileSeriesChange={setTrafficSeries}
              repositoryId={repo.id}
              repoBase={repoBase}
              traffic={traffic}
              period={period}
              showServicePaths={showServicePaths}
              onShowServicePathsChange={setShowServicePaths}
              showGrowthEvents={modules.growthEvents}
            />
          ) : null}
        </div>
      )}
      {tab === "stats" && modules.stats && (
        <RepositoryStatsPanel
          repositoryId={repo.id}
          period={period}
          selectedMobileSeries={statsSeries}
          onMobileSeriesChange={setStatsSeries}
        />
      )}
      {tab === "topics" && modules.topics && (
        <div className="space-y-3">
          <DetailSectionStatus
            loading={topicsLoading}
            error={topicsError}
            hasData={topicsVisibility.length > 0 || knownTopics.length > 0}
            loadingLabel="Loading topics visibility…"
            onRetry={() => {
              void reloadTopics();
            }}
          />
          {canShowLoadedSection(
            topicsLoading,
            topicsError,
            topicsVisibility.length > 0 || knownTopics.length > 0,
          ) ? (
            <TopicsPanel
              repositoryId={repo.id}
              repoBase={repoBase}
              language={repo.language}
              scope={scope}
              period={period}
              visibility={topicsVisibility}
              knownTopics={knownTopics}
              runningQueryId={runningQueryId}
              runningAll={runningAll}
              allowMutations={allowMutations}
              showGrowthEvents={modules.growthEvents}
              onRun={(watchId) => {
                void runTopicWatch(watchId);
              }}
            />
          ) : null}
        </div>
      )}
      {tab === "search" && modules.search && (
        <div className="space-y-3">
          <DetailSectionStatus
            loading={searchLoading}
            error={searchError}
            hasData={visibility.length > 0}
            loadingLabel="Loading search visibility…"
            onRetry={() => {
              void reloadSearch();
            }}
          />
          {canShowLoadedSection(searchLoading, searchError, visibility.length > 0) ? (
            <SearchPanel
              repositoryId={repo.id}
              repoBase={repoBase}
              period={period}
              visibility={visibility}
              queryText={queryText}
              setQueryText={(value) => {
                setQueryText(value);
                setQueryError(null);
              }}
              queryError={queryError}
              runningQueryId={runningQueryId}
              runningAll={runningAll}
              allowMutations={allowMutations}
              showGrowthEvents={modules.growthEvents}
              onCreate={() => void createQuery()}
              onRun={(queryId) => {
                void runQuery(queryId);
              }}
              onDelete={(queryId) => void deleteQuery(queryId)}
            />
          ) : null}
        </div>
      )}
    </div>
  );
}

function StatDivider() {
  return <span className="w-px shrink-0 self-stretch bg-border" aria-hidden="true" />;
}

function StarIcon() {
  return (
    <svg viewBox="0 0 16 16" className="h-4 w-4 shrink-0" aria-hidden="true">
      <path
        fill="currentColor"
        d="M8 .25a.75.75 0 0 1 .673.418l1.882 3.815 4.21.612a.75.75 0 0 1 .416 1.279l-3.046 2.97.719 4.192a.75.75 0 0 1-1.088.791L8 12.347l-3.766 1.98a.75.75 0 0 1-1.088-.79l.72-4.194L.818 6.374a.75.75 0 0 1 .416-1.28l4.21-.611L7.327.668A.75.75 0 0 1 8 .25Zm0 2.445L6.615 5.5a.75.75 0 0 1-.564.41l-3.097.45 2.24 2.184a.75.75 0 0 1 .216.664l-.528 3.084 2.769-1.456a.75.75 0 0 1 .698 0l2.77 1.456-.53-3.084a.75.75 0 0 1 .216-.664l2.24-2.183-3.096-.45a.75.75 0 0 1-.564-.41L8 2.694Z"
      />
    </svg>
  );
}

function ForkIcon() {
  return (
    <svg viewBox="0 0 16 16" className="h-4 w-4 shrink-0" aria-hidden="true">
      <path
        fill="currentColor"
        d="M5 5.372v.878c0 .414.336.75.75.75h4.5a.75.75 0 0 0 .75-.75v-.878a2.25 2.25 0 1 1 1.5 0v.878a2.25 2.25 0 0 1-2.25 2.25h-1.5v2.128a2.251 2.251 0 1 1-1.5 0V8.5h-1.5A2.25 2.25 0 0 1 3.5 6.25v-.878a2.25 2.25 0 1 1 1.5 0ZM5 3.25a.75.75 0 1 0-1.5 0 .75.75 0 0 0 1.5 0Zm6.75.75a.75.75 0 1 0 0-1.5.75.75 0 0 0 0 1.5Zm-3 8.75a.75.75 0 1 0-1.5 0 .75.75 0 0 0 1.5 0Z"
      />
    </svg>
  );
}

function WatchIcon() {
  return (
    <svg viewBox="0 0 16 16" className="h-4 w-4 shrink-0" aria-hidden="true">
      <path
        fill="currentColor"
        d="M8 2c1.981 0 3.671.992 4.933 2.078 1.27 1.091 2.187 2.345 2.637 3.023a1.62 1.62 0 0 1 0 1.798c-.45.678-1.367 1.932-2.637 3.023C11.67 13.008 9.981 14 8 14c-1.981 0-3.671-.992-4.933-2.078C1.797 10.83.88 9.576.43 8.898a1.62 1.62 0 0 1 0-1.798c.45-.677 1.367-1.931 2.637-3.022C4.33 2.992 6.019 2 8 2ZM1.679 7.823C2.062 7.246 2.9 6.113 4.052 5.123 5.2 4.137 6.537 3.5 8 3.5s2.8.637 3.948 1.623c1.153.99 1.99 2.123 2.373 2.7a.137.137 0 0 1 0 .222c-.384.577-1.22 1.71-2.373 2.7-1.147.986-2.485 1.623-3.948 1.623s-2.8-.637-3.948-1.623c-1.153-.99-1.99-2.123-2.373-2.7a.137.137 0 0 1 0-.222ZM8 10.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5Zm0-1.5a1 1 0 1 1 0-2 1 1 0 0 1 0 2Z"
      />
    </svg>
  );
}

function ContributorsIcon() {
  return (
    <svg viewBox="0 0 16 16" className="h-4 w-4 shrink-0" aria-hidden="true">
      <path
        fill="currentColor"
        d="M2 5.5a3.5 3.5 0 1 1 5.898 2.549 5.508 5.508 0 0 1 3.034 4.084.75.75 0 1 1-1.482.235 4 4 0 0 0-7.9 0 .75.75 0 0 1-1.482-.236A5.507 5.507 0 0 1 3.102 8.05 3.493 3.493 0 0 1 2 5.5ZM11 4a3.001 3.001 0 0 1 2.22 5.018 5.01 5.01 0 0 1 2.7 3.412.75.75 0 0 1-1.477.248A3.492 3.492 0 0 0 12.5 9.5h-1.75a.75.75 0 0 1-.183-1.478A3.001 3.001 0 0 1 11 4Zm-5.5 1.5a2 2 0 1 0-.001 3.999A2 2 0 0 0 5.5 5.5Z"
      />
    </svg>
  );
}

function SectionTitle({ icon: Icon, children }: { icon: LucideIcon; children: string }) {
  return (
    <h2 className="mb-4 flex items-center gap-2 font-medium">
      <Icon className="size-5 shrink-0 text-slate-500" aria-hidden="true" />
      {children}
    </h2>
  );
}

function FieldLabel({ icon: Icon, children }: { icon: LucideIcon; children: string }) {
  return (
    <dt className="flex items-center gap-2 text-muted-foreground">
      <Icon className="size-4 shrink-0 text-slate-500" aria-hidden="true" />
      {children}
    </dt>
  );
}

function Overview({
  repo,
  lastCollection,
  trafficGap,
  showStats,
  showCollectionStatus,
}: {
  repo: Repository;
  lastCollection?: CollectionRun;
  trafficGap?: RepositoryTraffic["trafficGap"];
  showStats: boolean;
  showCollectionStatus: boolean;
}) {
  const about = repo.description?.trim();
  const { collectionExpected } = useDashboardView();
  return (
    <div className="space-y-4">
      {about && (
        <Card>
          <SectionTitle icon={Info}>About this repository</SectionTitle>
          <p className="text-sm font-normal text-muted-foreground">{about}</p>
        </Card>
      )}
      <TopicsCard topics={repo.topics ?? []} />
      <div className="grid gap-4 md:grid-cols-2">
        <Card className="h-full">
          <SectionTitle icon={Package}>Overview</SectionTitle>
          <dl className="grid grid-cols-2 gap-x-4 gap-y-3 text-sm">
            <FieldLabel icon={UserRound}>Owner</FieldLabel>
            <dd>{repo.owner.login}</dd>
            <FieldLabel icon={LockKeyhole}>Visibility</FieldLabel>
            <dd>{repo.visibility}</dd>
            {showStats && (
              <>
                <FieldLabel icon={Star}>Stars</FieldLabel>
                <dd>{formatNumber(repo.stars)}</dd>
                <FieldLabel icon={Eye}>Watchers</FieldLabel>
                <dd>{formatNumber(repo.watchers)}</dd>
                <FieldLabel icon={GitFork}>Forks</FieldLabel>
                <dd>{formatNumber(repo.forks)}</dd>
                <FieldLabel icon={UsersRound}>Contributors</FieldLabel>
                <dd>{formatNumber(repo.contributors)}</dd>
              </>
            )}
            <FieldLabel icon={Code2}>Language</FieldLabel>
            <dd>{repo.language ?? "—"}</dd>
            <FieldLabel icon={GitBranch}>Default branch</FieldLabel>
            <dd>{repo.defaultBranch ?? "—"}</dd>
            <FieldLabel icon={Clock3}>Last commit</FieldLabel>
            <dd>{formatSyncTime(repo.lastCommitAt) ?? "—"}</dd>
            <FieldLabel icon={RefreshCw}>Last GitHub update</FieldLabel>
            <dd>{formatSyncTime(repo.githubUpdatedAt) ?? "—"}</dd>
            <FieldLabel icon={ExternalLink}>GitHub</FieldLabel>
            <dd>
              <a
                className="text-primary hover:underline"
                href={repo.githubUrl ?? `https://github.com/${repo.fullName}`}
                target="_blank"
                rel="noreferrer"
              >
                Open repository
              </a>
            </dd>
          </dl>
        </Card>
        {showCollectionStatus && collectionExpected !== false && (
          <CollectionStatusCard run={lastCollection} trafficGap={trafficGap} />
        )}
      </div>
      {repo.health && <RepositoryHealthSection health={repo.health} />}
    </div>
  );
}

function TopicsCard({ topics }: { topics: string[] }) {
  return (
    <Card>
      <SectionTitle icon={Tag}>Topics</SectionTitle>
      {topics.length === 0 ? (
        <p className="text-sm text-muted-foreground">No topics yet.</p>
      ) : (
        <div className="flex flex-wrap gap-2">
          {topics.map((name) => (
            <span
              key={name}
              className="inline-flex rounded-full bg-[#ddf4ff] px-2.5 py-0.5 text-xs font-medium text-[#0969da]"
            >
              {name}
            </span>
          ))}
        </div>
      )}
    </Card>
  );
}

function HealthScoreLink({
  title,
  items,
  onClick,
}: {
  title: string;
  items: { label: string; passed: boolean }[];
  onClick: () => void;
}) {
  const passed = items.filter((item) => item.passed).length;
  const percent = items.length === 0 ? 0 : Math.round((passed / items.length) * 100);
  return (
    <button
      type="button"
      onClick={onClick}
      className="inline-grid justify-items-stretch gap-1 text-left text-sm text-foreground"
    >
      <span className="whitespace-nowrap">
        {title} {passed}/{items.length}
      </span>
      <span className="h-1 overflow-hidden rounded-full bg-muted" aria-hidden="true">
        <span
          className="block h-full rounded-full bg-emerald-500"
          style={{ width: `${percent}%` }}
        />
      </span>
    </button>
  );
}

function RepositoryHealthSection({ health }: { health: RepositoryHealth }) {
  return (
    <Card id="repository-health">
      <div className="grid gap-8 md:grid-cols-2">
        <HealthCheckList title="Discoverability" icon={Search} items={health.discoverability} />
        <HealthCheckList
          title="Community Standards"
          icon={UsersRound}
          items={health.communityStandards}
        />
      </div>
    </Card>
  );
}

function HealthCheckList({
  title,
  icon: Icon,
  items,
}: {
  title: string;
  icon: LucideIcon;
  items: { label: string; passed: boolean }[];
}) {
  return (
    <div>
      <h3 className="mb-3 flex items-center gap-2 text-sm font-medium">
        <Icon className="size-5 shrink-0 text-slate-500" aria-hidden="true" />
        {title}
      </h3>
      <div className="space-y-2 text-sm">
        {items.map((item) => (
          <div
            key={item.label}
            className={cn(
              "flex items-center gap-2",
              item.passed ? "text-emerald-700" : "text-muted-foreground",
            )}
          >
            {item.passed ? (
              <CircleCheck className="size-4 shrink-0" aria-hidden="true" />
            ) : (
              <Circle className="size-4 shrink-0 text-slate-500" aria-hidden="true" />
            )}
            <span>{item.label}</span>
          </div>
        ))}
      </div>
    </div>
  );
}

function CollectionStatusCard({
  run,
  trafficGap,
}: {
  run?: CollectionRun;
  trafficGap?: RepositoryTraffic["trafficGap"];
}) {
  if (trafficGap?.reason === "COLLECTION_NOT_EXECUTED") {
    return (
      <Card className="h-full">
        <CollectionTitle />
        <p className="text-sm">⛔ {repositoryGapText(trafficGap)}</p>
      </Card>
    );
  }
  if (!run) {
    return (
      <Card className="h-full">
        <CollectionTitle />
        <h3 className="font-medium">No collection data yet.</h3>
        <p className="mt-2 text-sm text-muted-foreground">
          Run your first collection to fetch GitHub repository statistics.
        </p>
      </Card>
    );
  }

  const failed = run.jobs.find((job) => job.status === "FAILED");
  const failureReason = collectionFailureReason(failed?.errorMessage, failed?.jobType);
  return (
    <Card className="h-full">
      <CollectionTitle success={run.status === "SUCCESS" && !trafficGap} />
      {run.status === "FAILED" && (
        <h3 className="mb-2 font-medium text-red-700">Collection failed</h3>
      )}
      <div className="text-sm">
        {formatBusinessDate(run.businessDate)} · {run.status}
      </div>
      <div className="mt-1 text-sm text-muted-foreground">
        Execution: {run.successfulJobs} / {run.plannedJobs} successful
      </div>
      {(run.completedAt || run.createdAt) && (
        <div className="mt-1 text-sm text-muted-foreground">
          Last collection: {formatSyncTime(run.completedAt ?? run.createdAt)}
        </div>
      )}
      <p className="mt-2 text-sm">
        Traffic data availability:{" "}
        {trafficGap ? repositoryGapText(trafficGap) : "No missing latest-day data reported"}
      </p>
      {failureReason && <p className="mt-2 text-sm">{failureReason}</p>}
      <div className="mt-4 divide-y divide-border text-sm">
        {run.jobs.map((job) => (
          <JobRow
            key={job.jobType}
            job={job}
            businessDate={run.businessDate}
            trafficGap={trafficGap}
          />
        ))}
      </div>
    </Card>
  );
}

function JobRow({
  job,
  businessDate,
  trafficGap,
}: {
  job: CollectionJob;
  businessDate: string;
  trafficGap?: RepositoryTraffic["trafficGap"];
}) {
  if (job.status === "FAILED") {
    return (
      <div className="py-2 text-sm text-red-700">
        ⛔ Collection failed for {formatChartAxisDate(businessDate)}.
      </div>
    );
  }
  if (job.jobType === "TRAFFIC" && trafficGap?.reason === "GITHUB_DATA_MISSING") {
    return <div className="py-2 text-sm text-amber-700">⚠ {trafficJobWarning(trafficGap)}</div>;
  }
  const success = job.status === "SUCCESS";
  return (
    <div
      className={cn(
        "flex items-center gap-2 py-2",
        success ? "text-emerald-700" : "text-muted-foreground",
      )}
    >
      {success ? (
        <Check className="size-4 shrink-0" aria-hidden="true" />
      ) : (
        <Circle className="size-4 shrink-0 text-slate-500" aria-hidden="true" />
      )}
      <span>{JOB_LABELS[job.jobType] ?? job.jobType}</span>
    </div>
  );
}

function CollectionTitle({ success = false }: { success?: boolean }) {
  return (
    <div className="mb-4 flex items-center gap-2">
      <CircleCheck className="size-5 shrink-0 text-slate-500" aria-hidden="true" />
      <h2 className="font-medium">Collection Status</h2>
      {success && (
        <CircleCheck className="ml-auto size-8 shrink-0 text-emerald-600" aria-hidden="true" />
      )}
    </div>
  );
}

function GrowthEventsTab({ repositoryId, period }: { repositoryId: number; period: Period }) {
  const { events, error, loading, reload } = useRepositoryGrowthEvents(repositoryId, period);
  const hasEvents = events.length > 0;

  return (
    <div className="space-y-4">
      <GrowthEventsStatus loading={loading} error={error} hasEvents={hasEvents} onRetry={reload} />
      {canShowGrowthEventsList(loading, error, hasEvents) ? (
        <GrowthEventsPanel repositoryId={repositoryId} events={events} onChanged={reload} />
      ) : null}
      <GrowthEventSettingsCard repositoryId={repositoryId} />
    </div>
  );
}

function TrafficPanel({
  selectedMobileSeries,
  onMobileSeriesChange,
  repositoryId,
  repoBase,
  traffic,
  period,
  showServicePaths,
  onShowServicePathsChange,
  showGrowthEvents,
}: {
  repositoryId: number;
  repoBase: string;
  traffic: RepositoryTraffic;
  period: Period;
  selectedMobileSeries: string;
  onMobileSeriesChange: (name: string) => void;
  showServicePaths: boolean;
  onShowServicePathsChange: (next: boolean) => void;
  showGrowthEvents: boolean;
}) {
  const { events, error, loading, reload } = useRepositoryGrowthEvents(
    repositoryId,
    period,
    showGrowthEvents,
  );

  return (
    <div className="space-y-3">
      {showGrowthEvents && (
        <GrowthEventsStatus
          loading={loading}
          error={error}
          hasEvents={events.length > 0}
          onRetry={reload}
        />
      )}
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <TrafficKpiCard
          label="Visitors"
          coverage={traffic.totals.uniqueVisitors.coverage}
          previousCoverage={traffic.totals.uniqueVisitors.previousCoverage}
          value={traffic.totals.uniqueVisitors.value}
          growthPercent={traffic.totals.uniqueVisitors.growthPercent}
          period={period}
          series={traffic.traffic.map((point) => point.uniqueVisitors)}
        />
        <TrafficKpiCard
          label="Views"
          coverage={traffic.totals.views.coverage}
          previousCoverage={traffic.totals.views.previousCoverage}
          value={traffic.totals.views.value}
          growthPercent={traffic.totals.views.growthPercent}
          period={period}
          series={traffic.traffic.map((point) => point.views)}
        />
        <TrafficKpiCard
          label="Clones"
          coverage={traffic.totals.clones.coverage}
          previousCoverage={traffic.totals.clones.previousCoverage}
          value={traffic.totals.clones.value}
          growthPercent={traffic.totals.clones.growthPercent}
          period={period}
          series={traffic.traffic.map((point) => point.clones)}
        />
        <TrafficKpiCard
          label="Unique Cloners"
          coverage={traffic.totals.uniqueCloners.coverage}
          previousCoverage={traffic.totals.uniqueCloners.previousCoverage}
          value={traffic.totals.uniqueCloners.value}
          growthPercent={traffic.totals.uniqueCloners.growthPercent}
          period={period}
          series={traffic.traffic.map((point) => point.uniqueCloners)}
        />
      </div>
      <ChartCard
        title="Traffic"
        events={showGrowthEvents ? events : []}
        repositoryId={repositoryId}
        period={period}
        context={`repository:${repositoryId}:traffic`}
        onEventsChanged={reload}
        mobileSeries={REPO_TRAFFIC_SERIES}
        selectedMobileSeries={selectedMobileSeries}
        onMobileSeriesChange={onMobileSeriesChange}
      >
        {!traffic.traffic.some(
          (point) =>
            point.views != null ||
            point.uniqueVisitors != null ||
            point.clones != null ||
            point.uniqueCloners != null,
        ) ? (
          <p role="status" className="py-12 text-center text-sm text-muted-foreground">
            No traffic data for selected period
          </p>
        ) : (
          <ChartModePlot
            accessibleTitle="Repository Traffic"
            chartId={repoTrafficChartId(repositoryId)}
            series={REPO_TRAFFIC_SERIES}
            style={{ height: 360, width: "100%" }}
            build={({ events: marked }) =>
              trafficChartOption(traffic.traffic, marked, period, traffic.trafficGap)
            }
          />
        )}
      </ChartCard>
      <SnapshotCards
        repositoryId={repositoryId}
        historyBasePath={repoBase}
        referrers={traffic.referrers}
        referrerSnapshotAt={traffic.referrerSnapshotAt}
        paths={traffic.paths}
        pathSnapshotAt={traffic.pathSnapshotAt}
        showServicePaths={showServicePaths}
        onShowServicePathsChange={onShowServicePathsChange}
      />
    </div>
  );
}

const QUERY_ASC_FIRST_KEYS = ["name", "rank", "best"] as const;

function normalizeSearchQuery(value: string) {
  return value.trim().replace(/\s+/g, " ").toLowerCase();
}

function TopicsPanel({
  repositoryId,
  repoBase,
  language,
  scope,
  period,
  visibility,
  knownTopics,
  runningQueryId,
  runningAll,
  allowMutations = true,
  showGrowthEvents,
  onRun,
}: {
  repositoryId: number;
  repoBase: string;
  language?: string;
  scope: TopicScope;
  period: Period;
  visibility: TopicHistory[];
  knownTopics: TopicHistory[];
  runningQueryId: number | null;
  runningAll: boolean;
  allowMutations?: boolean;
  showGrowthEvents: boolean;
  onRun: (id: number) => void;
}) {
  const mobile = useIsMobileChart();
  prepareSeriesStyles(visibility.map((item) => `topic:${repositoryId}:${scope}:${item.watch.id}`));
  const [hoveredWatchId, setHoveredWatchId] = useState<number | null>(null);
  const knownSamples = useMemo(
    () => knownTopics.map((item) => ({ slug: item.watch.topic, rank: item.currentRank })),
    [knownTopics],
  );
  const topicSelectionKey = `${repositoryId}:${knownSamples.map((item) => `${item.slug}:${item.rank}`).join(",")}`;
  const [seenTopicSelectionKey, setSeenTopicSelectionKey] = useState(topicSelectionKey);
  const [selectedSlugs, setSelectedSlugs] = useState<string[]>(() =>
    knownSamples.length === 0 ? [] : resolveTopicSelection(repositoryId, knownSamples),
  );
  if (topicSelectionKey !== seenTopicSelectionKey) {
    setSeenTopicSelectionKey(topicSelectionKey);
    if (knownSamples.length > 0) {
      setSelectedSlugs(resolveTopicSelection(repositoryId, knownSamples));
    }
  }
  const { sortKey, sortDir, toggle } = useTableSort({
    tableId: "topic-watches",
    scope: repositoryId,
    keys: QUERY_SORT_KEYS,
    initial: { key: "rank", dir: "asc" },
    ascFirst: QUERY_ASC_FIRST_KEYS,
  });

  const sorted = useMemo(
    () => sortTopicHistories(visibility, sortKey, sortDir),
    [visibility, sortKey, sortDir],
  );

  const searchBusy =
    runningAll ||
    runningQueryId != null ||
    visibility.some(
      (item) =>
        item.searchStatus === "RUNNING" ||
        item.searchStatus === "READY" ||
        item.searchStatus === "RETRY",
    );
  const scopeQuery = scope === "language" ? "?scope=language" : "";
  const lineVisibility = useChartVisibility(repoTopicsChartId(repositoryId, scope));
  const topicKey = (slug: string) =>
    `topic:${repositoryId}:${scope}:${visibility.find((item) => item.watch.topic === slug)?.watch.id}`;
  const selected = new Set(
    selectedSlugs.filter((slug) => lineVisibility.isVisible(topicKey(slug))),
  );
  const visibleSlugs = visibility.map((item) => item.watch.topic);
  const allChecked = visibleSlugs.length > 0 && visibleSlugs.every((slug) => selected.has(slug));

  function writeSelection(slugs: string[], reveal: string[] = []) {
    slugs = [...new Set(slugs)];
    setSelectedSlugs(slugs);
    writeTopicSelection(repositoryId, slugs);
    if (reveal.length > 0) {
      lineVisibility.reveal(reveal.map(topicKey));
    }
  }

  return (
    <div className="space-y-4">
      <TopicVisibilityKpis
        repositoryId={repositoryId}
        period={period}
        scope={scope}
        topicCount={visibility.length}
      />
      <CombinedTopicRankChart
        repositoryId={repositoryId}
        scope={scope}
        period={period}
        visibility={visibility}
        selectedSlugs={selectedSlugs}
        highlightWatchId={hoveredWatchId}
        showGrowthEvents={showGrowthEvents}
      />
      <Card>
        <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
          <h2 className="font-medium">Topics</h2>
        </div>
        {visibility.length === 0 ? (
          <p className="text-sm text-muted-foreground">
            {language && scope === "language"
              ? "No language-scoped topic watches yet."
              : "No topics yet. Add topics to the repository on GitHub."}
          </p>
        ) : mobile ? (
          <WatchListCards
            nameLabel="Topic"
            sortKey={sortKey}
            sortDir={sortDir}
            toggle={toggle}
            allChecked={allChecked}
            onToggleAll={() => {
              const hidden = selectedSlugs.filter((slug) => !visibleSlugs.includes(slug));
              writeSelection(
                allChecked ? hidden : [...hidden, ...visibleSlugs],
                allChecked ? [] : visibleSlugs,
              );
            }}
            rows={sorted.map((item) => {
              const running =
                runningQueryId === item.watch.id ||
                ["RUNNING", "READY", "RETRY"].includes(item.searchStatus ?? "");
              return {
                id: item.watch.id,
                name: item.watch.topic,
                href: `${repoBase}/topics/${encodeURIComponent(item.watch.topic)}${scopeQuery}`,
                seriesKey: `topic:${repositoryId}:${scope}:${item.watch.id}`,
                checked: selected.has(item.watch.topic),
                onToggle: () => {
                  const checked = selected.has(item.watch.topic);
                  writeSelection(
                    checked
                      ? selectedSlugs.filter((slug) => slug !== item.watch.topic)
                      : [...selectedSlugs, item.watch.topic],
                    checked ? [] : [item.watch.topic],
                  );
                },
                rank: item.currentRank,
                limit: item.watch.resultLimit,
                change: item.change,
                change7d: item.change7d,
                change30d: item.change30d,
                best: item.bestRank,
                total: item.totalResults,
                updated: item.lastChecked,
                actions: allowMutations ? (
                  <Button
                    className="bg-muted text-foreground"
                    disabled={running || searchBusy}
                    onClick={() => onRun(item.watch.id)}
                  >
                    {running || runningAll ? "Running..." : "Run"}
                  </Button>
                ) : undefined,
              };
            })}
          />
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead>
                <tr className="text-left text-muted-foreground">
                  <th className="py-2 pr-3">
                    <input
                      ref={(node) => {
                        if (node) {
                          node.indeterminate =
                            selectedSlugs.length > 0 &&
                            visibleSlugs.some((slug) => selected.has(slug)) &&
                            !allChecked;
                        }
                      }}
                      type="checkbox"
                      aria-label="Chart lines"
                      checked={allChecked}
                      onChange={() => {
                        const hidden = selectedSlugs.filter((slug) => !visibleSlugs.includes(slug));
                        writeSelection(
                          allChecked ? hidden : [...hidden, ...visibleSlugs],
                          allChecked ? [] : visibleSlugs,
                        );
                      }}
                    />
                  </th>
                  <QuerySortHeader
                    label="Topic"
                    align="left"
                    className="py-2 pr-4"
                    active={sortKey === "name"}
                    dir={sortDir}
                    onClick={() => toggle("name")}
                  />
                  <QuerySortHeader
                    label="Rank"
                    active={sortKey === "rank"}
                    dir={sortDir}
                    onClick={() => toggle("rank")}
                  />
                  <QuerySortHeader
                    label="Change"
                    active={sortKey === "change"}
                    dir={sortDir}
                    onClick={() => toggle("change")}
                  />
                  <QuerySortHeader
                    label="7d"
                    active={sortKey === "change7d"}
                    dir={sortDir}
                    onClick={() => toggle("change7d")}
                  />
                  <QuerySortHeader
                    label="30d"
                    active={sortKey === "change30d"}
                    dir={sortDir}
                    onClick={() => toggle("change30d")}
                  />
                  <QuerySortHeader
                    label="Best"
                    active={sortKey === "best"}
                    dir={sortDir}
                    onClick={() => toggle("best")}
                  />
                  <QuerySortHeader
                    label="Results"
                    active={sortKey === "results"}
                    dir={sortDir}
                    onClick={() => toggle("results")}
                  />
                  <QuerySortHeader
                    label="Updated"
                    active={sortKey === "updated"}
                    dir={sortDir}
                    onClick={() => toggle("updated")}
                  />
                  <th className="py-2 pl-3" />
                </tr>
              </thead>
              <tbody>
                {sorted.map((item) => {
                  const running =
                    runningQueryId === item.watch.id ||
                    item.searchStatus === "RUNNING" ||
                    item.searchStatus === "READY" ||
                    item.searchStatus === "RETRY";
                  const rankChange = formatQueryRankChange(item.change);
                  return (
                    <tr
                      key={item.watch.id}
                      className={cn("border-t", hoveredWatchId === item.watch.id && "bg-muted/60")}
                      onMouseEnter={() => setHoveredWatchId(item.watch.id)}
                      onMouseLeave={() => setHoveredWatchId(null)}
                    >
                      <td className="py-3 pr-3">
                        <input
                          type="checkbox"
                          aria-label={`Chart line for ${item.watch.topic}`}
                          checked={selected.has(item.watch.topic)}
                          onChange={(event) => {
                            const next = event.target.checked
                              ? [...selectedSlugs, item.watch.topic]
                              : selectedSlugs.filter((slug) => slug !== item.watch.topic);
                            writeSelection(next, event.target.checked ? [item.watch.topic] : []);
                          }}
                        />
                      </td>
                      <td className="py-3 pr-4">
                        <span className="inline-flex items-center gap-2">
                          {selected.has(item.watch.topic) && (
                            <SeriesSwatch
                              style={seriesStyle(`topic:${repositoryId}:${scope}:${item.watch.id}`)}
                            />
                          )}
                          <Link
                            className="text-primary hover:underline"
                            to={`${repoBase}/topics/${encodeURIComponent(item.watch.topic)}${scopeQuery}`}
                          >
                            {item.watch.topic}
                          </Link>
                        </span>
                      </td>
                      <td className="px-3 py-3 text-right">
                        {formatRank(item.currentRank, item.watch.resultLimit)}
                      </td>
                      <td
                        className={cn(
                          "whitespace-nowrap px-3 py-3 text-right font-medium",
                          growthClass(rankChange.direction),
                        )}
                      >
                        {rankChange.label}
                      </td>
                      <td className="px-3 py-3 text-right">{formatDelta(item.change7d)}</td>
                      <td className="px-3 py-3 text-right">{formatDelta(item.change30d)}</td>
                      <td className="px-3 py-3 text-right">
                        {formatRank(item.bestRank, item.watch.resultLimit)}
                      </td>
                      <td className="px-3 py-3 text-right">{formatNumber(item.totalResults)}</td>
                      <td className="whitespace-nowrap px-3 py-3 text-right text-muted-foreground">
                        {formatSyncTime(item.lastChecked) ?? "—"}
                      </td>
                      <td className="py-3 pl-3">
                        {allowMutations && (
                          <div className="flex justify-end">
                            <Button
                              className="bg-muted text-foreground"
                              disabled={running || searchBusy}
                              onClick={() => onRun(item.watch.id)}
                            >
                              {running || runningAll ? "Running..." : "Run"}
                            </Button>
                          </div>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </Card>
    </div>
  );
}

function CombinedTopicRankChart({
  repositoryId,
  scope,
  period,
  visibility,
  selectedSlugs,
  highlightWatchId,
  showGrowthEvents,
}: {
  repositoryId: number;
  scope: TopicScope;
  period: Period;
  visibility: TopicHistory[];
  selectedSlugs: string[];
  highlightWatchId: number | null;
  showGrowthEvents: boolean;
}) {
  const { events, error, loading, reload } = useRepositoryGrowthEvents(
    repositoryId,
    period,
    showGrowthEvents,
  );

  const drawn = useMemo(
    () => visibility.filter((item) => selectedSlugs.includes(item.watch.topic)),
    [visibility, selectedSlugs],
  );

  const dates = useMemo(
    () =>
      datesFromHistory(
        drawn.map((item) => item.points),
        drawn.flatMap((item) => item.missedDates ?? []),
      ),
    [drawn],
  );
  const rankSeries = useMemo(
    () =>
      drawn.map((item) => ({
        name: item.watch.topic,
        points: item.points,
        expected: item.watch.enabled,
        limit: item.watch.resultLimit,
        missedDates: item.missedDates,
        highlighted: highlightWatchId === item.watch.id,
        dimmed: highlightWatchId != null && highlightWatchId !== item.watch.id,
        key: `topic:${repositoryId}:${scope}:${item.watch.id}`,
      })),
    [drawn, highlightWatchId, repositoryId, scope],
  );
  const series = useMemo(
    () =>
      drawn.map((item) => ({
        key: `topic:${repositoryId}:${scope}:${item.watch.id}`,
        name: item.watch.topic,
      })),
    [drawn, repositoryId, scope],
  );

  const eventsStatus = showGrowthEvents ? (
    <GrowthEventsStatus
      loading={loading}
      error={error}
      hasEvents={events.length > 0}
      onRetry={reload}
    />
  ) : null;

  if (drawn.length === 0) {
    return (
      <div className="space-y-3">
        {eventsStatus}
        <ChartCard
          title="Rank History"
          context={`repository:${repositoryId}:topics`}
          mobileSeries={[]}
        >
          <p className="text-sm text-muted-foreground">
            Select topics from the table to display rank history
          </p>
        </ChartCard>
      </div>
    );
  }
  return (
    <div className="space-y-3">
      {eventsStatus}
      <ChartCard
        title="Rank History"
        events={showGrowthEvents ? events : []}
        repositoryId={repositoryId}
        period={period}
        context={`repository:${repositoryId}:topics`}
        onEventsChanged={reload}
        mobileSeries={series}
      >
        <ChartModePlot
          chartId={repoTopicsChartId(repositoryId, scope)}
          series={series}
          persistSelection={false}
          style={{ height: 360, width: "100%" }}
          build={({ axis, events: marked }) =>
            rankHistoryOption({
              dates,
              legend: true,
              legendToggle: false,
              period,
              axis,
              events: marked,
              series: rankSeries,
            })
          }
        />
      </ChartCard>
    </div>
  );
}

function SearchPanel({
  repositoryId,
  repoBase,
  period,
  visibility,
  queryText,
  setQueryText,
  queryError,
  runningQueryId,
  runningAll,
  allowMutations = true,
  showGrowthEvents,
  onCreate,
  onRun,
  onDelete,
}: {
  repositoryId: number;
  repoBase: string;
  period: Period;
  visibility: SearchHistory[];
  queryText: string;
  setQueryText: (value: string) => void;
  queryError: string | null;
  runningQueryId: number | null;
  runningAll: boolean;
  allowMutations?: boolean;
  showGrowthEvents: boolean;
  onCreate: () => void;
  onRun: (id: number) => void;
  onDelete: (id: number) => void;
}) {
  const mobile = useIsMobileChart();
  prepareSeriesStyles(visibility.map((item) => `query:${item.query.id}`));
  const [hoveredQueryId, setHoveredQueryId] = useState<number | null>(null);
  const querySamples = visibility.map((item) => ({
    id: item.query.id,
    rank: item.currentRank,
  }));
  const [selectedIds, setSelectedIds] = useState<number[]>(() =>
    resolveSearchQuerySelection(repositoryId, querySamples),
  );
  const [selectionRepoId, setSelectionRepoId] = useState(repositoryId);
  if (selectionRepoId !== repositoryId) {
    setSelectionRepoId(repositoryId);
    setSelectedIds(resolveSearchQuerySelection(repositoryId, querySamples));
  }
  const { sortKey, sortDir, toggle } = useTableSort({
    tableId: "search-queries",
    scope: repositoryId,
    keys: QUERY_SORT_KEYS,
    initial: { key: null, dir: "asc" },
    ascFirst: QUERY_ASC_FIRST_KEYS,
  });

  const sorted = useMemo(() => {
    if (!sortKey) {
      return visibility;
    }
    const copy = [...visibility];
    copy.sort((left, right) => {
      const compared = compareQueryRows(left, right, sortKey, sortDir);
      if (compared !== 0) {
        return compared;
      }
      return left.query.id - right.query.id;
    });
    return copy;
  }, [visibility, sortKey, sortDir]);

  const duplicate = visibility.some(
    (item) =>
      normalizeSearchQuery(item.query.query) === normalizeSearchQuery(queryText) &&
      normalizeSearchQuery(queryText) !== "",
  );
  const searchBusy =
    runningAll ||
    runningQueryId != null ||
    visibility.some(
      (item) =>
        item.searchStatus === "RUNNING" ||
        item.searchStatus === "READY" ||
        item.searchStatus === "RETRY",
    );

  const lineVisibility = useChartVisibility(repoSearchChartId(repositoryId));
  const selected = new Set(selectedIds.filter((id) => lineVisibility.isVisible(`query:${id}`)));
  const allChecked =
    visibility.length > 0 && visibility.every((item) => selected.has(item.query.id));

  function writeSelection(ids: number[], reveal: number[] = []) {
    ids = [...new Set(ids)];
    setSelectedIds(ids);
    writeSearchQuerySelection(repositoryId, ids);
    // Reveal after selection commit so an empty selection cannot be overwritten by a
    // visibility store notification that re-renders with a stale selectedIds closure.
    if (reveal.length > 0) {
      lineVisibility.reveal(reveal.map((id) => `query:${id}`));
    }
  }

  return (
    <div className="space-y-4">
      <SearchVisibilityKpis repositoryId={repositoryId} period={period} />
      <CombinedRankChart
        repositoryId={repositoryId}
        period={period}
        visibility={visibility}
        highlightQueryId={hoveredQueryId}
        selectedIds={selectedIds}
        showGrowthEvents={showGrowthEvents}
      />
      <Card>
        {allowMutations ? (
          <>
            <div className="mb-3 flex items-baseline gap-3">
              <h2 className="font-medium">Search Queries</h2>
              <a
                className="text-sm font-normal text-primary underline"
                href="https://docs.github.com/en/search-github/searching-on-github/searching-for-repositories"
                target="_blank"
                rel="noreferrer"
              >
                Search syntax tips
              </a>
            </div>
            <div className="mb-4">
              <div className="flex gap-2">
                <input
                  className="min-w-0 flex-1 rounded-md border px-3 py-2 text-sm"
                  placeholder="transactional outbox language:java"
                  value={queryText}
                  onChange={(event) => setQueryText(event.target.value)}
                />
                <Button disabled={!queryText.trim() || duplicate} onClick={onCreate}>
                  Add query
                </Button>
              </div>
              {(queryError || duplicate) && (
                <p className="mt-2 text-sm text-red-700">
                  {queryError ?? "This search query is already tracked for the repository"}
                </p>
              )}
            </div>
          </>
        ) : (
          <h2 className="mb-3 font-medium">Search Queries</h2>
        )}
        {visibility.length === 0 ? (
          <p className="text-sm text-muted-foreground">
            {allowMutations
              ? "Add a search query to start tracking visibility."
              : "An administrator can configure search queries."}
          </p>
        ) : mobile ? (
          <WatchListCards
            nameLabel="Search Query"
            sortKey={sortKey}
            sortDir={sortDir}
            toggle={toggle}
            allChecked={allChecked}
            onToggleAll={() =>
              writeSelection(
                allChecked ? [] : visibility.map((item) => item.query.id),
                allChecked ? [] : visibility.map((item) => item.query.id),
              )
            }
            rows={sorted.map((item) => {
              const running =
                runningQueryId === item.query.id ||
                ["RUNNING", "READY", "RETRY"].includes(item.searchStatus ?? "");
              return {
                id: item.query.id,
                name: item.query.name,
                href: `${repoBase}/search-queries/${item.query.id}`,
                seriesKey: `query:${item.query.id}`,
                checked: selectedIds.includes(item.query.id),
                onToggle: () => {
                  const checked = selectedIds.includes(item.query.id);
                  writeSelection(
                    checked
                      ? selectedIds.filter((id) => id !== item.query.id)
                      : [...selectedIds, item.query.id],
                    checked ? [] : [item.query.id],
                  );
                },
                rank: item.currentRank,
                limit: item.query.resultLimit,
                change: item.change,
                change7d: item.change7d,
                change30d: item.change30d,
                best: item.bestRank,
                total: item.totalResults,
                updated: item.lastChecked,
                actions: allowMutations ? (
                  <>
                    <Button
                      className="bg-muted text-foreground"
                      disabled={running || searchBusy}
                      onClick={() => onRun(item.query.id)}
                    >
                      {running || runningAll ? "Running..." : "Run"}
                    </Button>
                    <Button
                      className="bg-muted text-red-700"
                      disabled={running}
                      onClick={() => onDelete(item.query.id)}
                    >
                      Delete
                    </Button>
                  </>
                ) : undefined,
              };
            })}
          />
        ) : (
          <>
            <div className="overflow-x-auto">
              <table className="w-full text-sm">
                <thead>
                  <tr className="text-left text-muted-foreground">
                    <th className="py-2 pr-3">
                      <input
                        ref={(node) => {
                          if (node) {
                            node.indeterminate = selectedIds.length > 0 && !allChecked;
                          }
                        }}
                        type="checkbox"
                        aria-label="Chart lines"
                        checked={allChecked}
                        onChange={() =>
                          writeSelection(
                            allChecked ? [] : visibility.map((item) => item.query.id),
                            allChecked ? [] : visibility.map((item) => item.query.id),
                          )
                        }
                      />
                    </th>
                    <QuerySortHeader
                      label="Search Query"
                      align="left"
                      className="py-2 pr-4"
                      active={sortKey === "name"}
                      dir={sortDir}
                      onClick={() => toggle("name")}
                    />
                    <QuerySortHeader
                      label="Rank"
                      active={sortKey === "rank"}
                      dir={sortDir}
                      onClick={() => toggle("rank")}
                    />
                    <QuerySortHeader
                      label="Change"
                      active={sortKey === "change"}
                      dir={sortDir}
                      onClick={() => toggle("change")}
                    />
                    <QuerySortHeader
                      label="7d"
                      active={sortKey === "change7d"}
                      dir={sortDir}
                      onClick={() => toggle("change7d")}
                    />
                    <QuerySortHeader
                      label="30d"
                      active={sortKey === "change30d"}
                      dir={sortDir}
                      onClick={() => toggle("change30d")}
                    />
                    <QuerySortHeader
                      label="Best"
                      active={sortKey === "best"}
                      dir={sortDir}
                      onClick={() => toggle("best")}
                    />
                    <QuerySortHeader
                      label="Results"
                      active={sortKey === "results"}
                      dir={sortDir}
                      onClick={() => toggle("results")}
                    />
                    <QuerySortHeader
                      label="Updated"
                      active={sortKey === "updated"}
                      dir={sortDir}
                      onClick={() => toggle("updated")}
                    />
                    <th className="py-2 pl-3" />
                  </tr>
                </thead>
                <tbody>
                  {sorted.map((item) => {
                    const running =
                      runningQueryId === item.query.id ||
                      item.searchStatus === "RUNNING" ||
                      item.searchStatus === "READY" ||
                      item.searchStatus === "RETRY";
                    const rankChange = formatQueryRankChange(item.change);
                    return (
                      <tr
                        key={item.query.id}
                        className={cn(
                          "border-t",
                          hoveredQueryId === item.query.id && "bg-muted/60",
                        )}
                        onMouseEnter={() => setHoveredQueryId(item.query.id)}
                        onMouseLeave={() => setHoveredQueryId(null)}
                      >
                        <td className="py-3 pr-3">
                          <input
                            type="checkbox"
                            aria-label={`Chart line for ${item.query.name}`}
                            checked={selected.has(item.query.id)}
                            onChange={(event) => {
                              const next = event.target.checked
                                ? [...selectedIds, item.query.id]
                                : selectedIds.filter((id) => id !== item.query.id);
                              writeSelection(next, event.target.checked ? [item.query.id] : []);
                            }}
                          />
                        </td>
                        <td className="py-3 pr-4">
                          <span className="inline-flex items-center gap-2">
                            {selected.has(item.query.id) && (
                              <SeriesSwatch style={seriesStyle(`query:${item.query.id}`)} />
                            )}
                            <Link
                              className="text-primary hover:underline"
                              to={`${repoBase}/search-queries/${item.query.id}`}
                            >
                              {item.query.name}
                            </Link>
                          </span>
                        </td>
                        <td className="px-3 py-3 text-right">
                          {formatRank(item.currentRank, item.query.resultLimit)}
                        </td>
                        <td
                          className={cn(
                            "whitespace-nowrap px-3 py-3 text-right font-medium",
                            growthClass(rankChange.direction),
                          )}
                        >
                          {rankChange.label}
                        </td>
                        <td className="px-3 py-3 text-right">{formatDelta(item.change7d)}</td>
                        <td className="px-3 py-3 text-right">{formatDelta(item.change30d)}</td>
                        <td className="px-3 py-3 text-right">
                          {formatRank(item.bestRank, item.query.resultLimit)}
                        </td>
                        <td className="px-3 py-3 text-right">{formatNumber(item.totalResults)}</td>
                        <td className="whitespace-nowrap px-3 py-3 text-right text-muted-foreground">
                          {formatSyncTime(item.lastChecked) ?? "—"}
                        </td>
                        <td className="py-3 pl-3">
                          {allowMutations && (
                            <div className="flex justify-end gap-2">
                              <Button
                                className="bg-muted text-foreground"
                                disabled={running || searchBusy}
                                onClick={() => onRun(item.query.id)}
                              >
                                {running || runningAll ? "Running..." : "Run"}
                              </Button>
                              <Button
                                className="bg-muted text-red-700"
                                disabled={running}
                                onClick={() => onDelete(item.query.id)}
                              >
                                Delete
                              </Button>
                            </div>
                          )}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </>
        )}
      </Card>
    </div>
  );
}

function QuerySortHeader({
  label,
  active,
  dir,
  align = "right",
  className,
  onClick,
}: {
  label: string;
  active: boolean;
  dir: "asc" | "desc";
  align?: "left" | "right";
  className?: string;
  onClick: () => void;
}) {
  return (
    <th className={cn(align === "right" ? "px-3 py-2 text-right" : "", className)}>
      <button
        type="button"
        className={cn("font-medium hover:text-foreground", active && "text-foreground")}
        onClick={onClick}
      >
        {label}
        {active ? (dir === "desc" ? " ↓" : " ↑") : ""}
      </button>
    </th>
  );
}

function CombinedRankChart({
  repositoryId,
  period,
  visibility,
  highlightQueryId,
  selectedIds,
  showGrowthEvents,
}: {
  repositoryId: number;
  period: Period;
  visibility: SearchHistory[];
  highlightQueryId: number | null;
  selectedIds: number[];
  showGrowthEvents: boolean;
}) {
  const { events, error, loading, reload } = useRepositoryGrowthEvents(
    repositoryId,
    period,
    showGrowthEvents,
  );

  const drawn = useMemo(
    () => visibility.filter((item) => selectedIds.includes(item.query.id)),
    [visibility, selectedIds],
  );
  const dates = useMemo(
    () =>
      datesFromHistory(
        drawn.map((item) => item.points),
        drawn.flatMap((item) => item.missedDates),
      ),
    [drawn],
  );
  const rankSeries = useMemo(
    () =>
      drawn.map((item) => ({
        name: item.query.name,
        points: item.points,
        expected: item.query.enabled,
        limit: item.query.resultLimit,
        missedDates: item.missedDates,
        highlighted: highlightQueryId === item.query.id,
        dimmed: highlightQueryId != null && highlightQueryId !== item.query.id,
        key: `query:${item.query.id}`,
      })),
    [drawn, highlightQueryId],
  );
  const series = useMemo(
    () => drawn.map((item) => ({ key: `query:${item.query.id}`, name: item.query.name })),
    [drawn],
  );

  const eventsStatus = showGrowthEvents ? (
    <GrowthEventsStatus
      loading={loading}
      error={error}
      hasEvents={events.length > 0}
      onRetry={reload}
    />
  ) : null;

  if (visibility.length === 0) {
    return (
      <div className="space-y-3">
        {eventsStatus}
        <ChartCard
          title="Rank History"
          context={`repository:${repositoryId}:search`}
          mobileSeries={[]}
        >
          <p className="text-sm text-muted-foreground">No search queries configured yet.</p>
        </ChartCard>
      </div>
    );
  }
  if (drawn.length > 0 && drawn.every((item) => item.points.length === 0)) {
    return (
      <div className="space-y-3">
        {eventsStatus}
        <ChartCard
          title="Rank History"
          context={`repository:${repositoryId}:search`}
          mobileSeries={[]}
        >
          <p className="text-sm text-muted-foreground">
            No rank history for the selected queries yet.
          </p>
        </ChartCard>
      </div>
    );
  }
  if (drawn.length === 0) {
    return (
      <div className="space-y-3">
        {eventsStatus}
        <ChartCard
          title="Rank History"
          context={`repository:${repositoryId}:search`}
          mobileSeries={[]}
        >
          <p className="text-sm text-muted-foreground">
            Select search queries from the table to display rank history
          </p>
        </ChartCard>
      </div>
    );
  }
  return (
    <div className="space-y-3">
      {eventsStatus}
      <ChartCard
        title="Rank History"
        events={showGrowthEvents ? events : []}
        repositoryId={repositoryId}
        period={period}
        context={`repository:${repositoryId}:search`}
        onEventsChanged={reload}
        mobileSeries={series}
      >
        <ChartModePlot
          chartId={repoSearchChartId(repositoryId)}
          series={series}
          persistSelection={false}
          style={{ height: 360, width: "100%" }}
          build={({ axis, events: marked }) =>
            rankHistoryOption({
              dates,
              legend: true,
              legendToggle: false,
              period,
              axis,
              events: marked,
              series: rankSeries,
            })
          }
        />
      </ChartCard>
    </div>
  );
}

function formatBusinessDate(value: string) {
  return new Intl.DateTimeFormat("en-US", {
    month: "short",
    day: "numeric",
    year: "numeric",
  }).format(new Date(`${value}T00:00:00`));
}
