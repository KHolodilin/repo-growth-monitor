import { METRIC_LABELS, TOP_STATS_METRICS, TOP_TRAFFIC_METRICS } from "../../lib/badges/config";
import type { TopCount, TopRankingMetric, TopSelectionMode } from "../../lib/badges/types";
import { SegmentedGroup, SegmentedOption, ToggleRow } from "./segmented";
import type { RepoOption } from "./RepositorySelection";

const PREFERRED_COUNTS: TopCount[] = [3, 5, 10];

export function TopRepositoriesOptions({
  count,
  ranking,
  selection,
  repositoryIds,
  repositories,
  excludeArchived,
  excludeForks,
  showPortfolioTotal,
  showComparisonBars,
  showOwner,
  onCount,
  onRanking,
  onSelection,
  onRepositoryIds,
  onExcludeArchived,
  onExcludeForks,
  onShowPortfolioTotal,
  onShowComparisonBars,
  onShowOwner,
}: {
  count: TopCount;
  ranking: TopRankingMetric;
  selection: TopSelectionMode;
  repositoryIds: number[];
  repositories: RepoOption[];
  excludeArchived: boolean;
  excludeForks: boolean;
  showPortfolioTotal: boolean;
  showComparisonBars: boolean;
  showOwner: boolean;
  onCount: (count: TopCount) => void;
  onRanking: (ranking: TopRankingMetric) => void;
  onSelection: (selection: TopSelectionMode) => void;
  onRepositoryIds: (ids: number[]) => void;
  onExcludeArchived: (value: boolean) => void;
  onExcludeForks: (value: boolean) => void;
  onShowPortfolioTotal: (value: boolean) => void;
  onShowComparisonBars: (value: boolean) => void;
  onShowOwner: (value: boolean) => void;
}) {
  const countOptions: TopCount[] =
    count === 4 || count === 6 ? [...PREFERRED_COUNTS, count] : PREFERRED_COUNTS;

  function toggleRepo(id: number) {
    if (repositoryIds.includes(id)) {
      onRepositoryIds(repositoryIds.filter((item) => item !== id));
      return;
    }
    if (repositoryIds.length >= count) {
      return;
    }
    onRepositoryIds([...repositoryIds, id]);
  }

  function move(id: number, delta: number) {
    const index = repositoryIds.indexOf(id);
    if (index < 0) {
      return;
    }
    const next = index + delta;
    if (next < 0 || next >= repositoryIds.length) {
      return;
    }
    const copy = [...repositoryIds];
    const [item] = copy.splice(index, 1);
    copy.splice(next, 0, item);
    onRepositoryIds(copy);
  }

  const overLimit = selection === "MANUAL" && repositoryIds.length > count;

  return (
    <div className="space-y-4">
      <div className="space-y-2">
        <p className="text-sm font-medium text-foreground">Metric</p>
        <p className="text-xs text-muted-foreground">Repository stats:</p>
        <SegmentedGroup label="Repository stats">
          {TOP_STATS_METRICS.map((value) => (
            <SegmentedOption
              key={value}
              selected={ranking === value}
              onClick={() => onRanking(value)}
            >
              {METRIC_LABELS[value]}
            </SegmentedOption>
          ))}
        </SegmentedGroup>
        <p className="text-xs text-muted-foreground">Traffic:</p>
        <SegmentedGroup label="Traffic metrics">
          {TOP_TRAFFIC_METRICS.map((value) => (
            <SegmentedOption
              key={value}
              selected={ranking === value}
              onClick={() => onRanking(value)}
            >
              {METRIC_LABELS[value]}
            </SegmentedOption>
          ))}
        </SegmentedGroup>
        {ranking === "STARS_GAINED" && (
          <p className="text-xs text-muted-foreground">
            Legacy: Stars gained over the selected period.
          </p>
        )}
      </div>

      <div className="space-y-2">
        <p className="text-sm font-medium text-foreground">Top count</p>
        <SegmentedGroup label="Top count">
          {countOptions.map((item) => (
            <SegmentedOption key={item} selected={count === item} onClick={() => onCount(item)}>
              {item === 4 || item === 6 ? `Legacy: Top ${item}` : String(item)}
            </SegmentedOption>
          ))}
        </SegmentedGroup>
      </div>

      <div className="space-y-2">
        <p className="text-sm font-medium text-foreground">Repositories</p>
        <SegmentedGroup label="Repositories">
          <SegmentedOption selected={selection === "AUTO"} onClick={() => onSelection("AUTO")}>
            Automatic ranking
          </SegmentedOption>
          <SegmentedOption selected={selection === "MANUAL"} onClick={() => onSelection("MANUAL")}>
            Choose repositories
          </SegmentedOption>
        </SegmentedGroup>
        {selection === "AUTO" ? (
          <p className="text-xs text-muted-foreground">
            Highest values first. Updates automatically.
          </p>
        ) : null}
      </div>

      {selection === "MANUAL" && (
        <div className="space-y-2">
          <p className="text-xs text-muted-foreground">
            Selected {repositoryIds.length} of {count}
          </p>
          {overLimit && (
            <p role="alert" className="text-sm text-red-700">
              Remove {repositoryIds.length - count} repositories to continue.
            </p>
          )}
          <ul className="space-y-1 rounded-md border p-2" aria-label="Choose repositories">
            {repositories.map((repo) => {
              const selected = repositoryIds.includes(repo.id);
              const order = repositoryIds.indexOf(repo.id);
              return (
                <li key={repo.id} className="flex items-center gap-2 text-sm">
                  <input
                    type="checkbox"
                    className="h-4 w-4 rounded border"
                    checked={selected}
                    onChange={() => toggleRepo(repo.id)}
                    aria-label={`Include ${repo.name}`}
                  />
                  <span className="min-w-0 flex-1 truncate">{repo.name}</span>
                  {selected && (
                    <span className="flex items-center gap-1">
                      <span className="text-xs text-muted-foreground">#{order + 1}</span>
                      <button
                        type="button"
                        className="rounded px-1 text-muted-foreground hover:text-foreground"
                        aria-label={`Move ${repo.name} up`}
                        onClick={() => move(repo.id, -1)}
                      >
                        ↑
                      </button>
                      <button
                        type="button"
                        className="rounded px-1 text-muted-foreground hover:text-foreground"
                        aria-label={`Move ${repo.name} down`}
                        onClick={() => move(repo.id, 1)}
                      >
                        ↓
                      </button>
                    </span>
                  )}
                </li>
              );
            })}
          </ul>
        </div>
      )}

      <div className="space-y-3">
        <ToggleRow
          label="Show portfolio total"
          checked={showPortfolioTotal}
          onChange={onShowPortfolioTotal}
        />
        <ToggleRow
          label="Show comparison bars"
          checked={showComparisonBars}
          onChange={onShowComparisonBars}
        />
        <ToggleRow
          label="Exclude archived"
          checked={excludeArchived}
          onChange={onExcludeArchived}
        />
        <ToggleRow label="Exclude forks" checked={excludeForks} onChange={onExcludeForks} />
        <ToggleRow label="Show owner" checked={showOwner} onChange={onShowOwner} />
      </div>
    </div>
  );
}
