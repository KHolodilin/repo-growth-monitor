import type {
  TopCount,
  TopExportLayout,
  TopRankingMetric,
  TopSelectionMode,
} from "../../lib/badges/types";
import { cn } from "../../lib/utils";
import type { RepoOption } from "./RepositorySelection";

const COUNTS: TopCount[] = [4, 6, 10];
const RANKINGS: { value: TopRankingMetric; label: string }[] = [
  { value: "STARS", label: "Stars" },
  { value: "VIEWS", label: "Views" },
  { value: "VISITORS", label: "Visitors" },
  { value: "UNIQUE_CLONERS", label: "Unique Cloners" },
  { value: "STARS_GAINED", label: "Stars gained" },
];

export function TopRepositoriesOptions({
  count,
  ranking,
  selection,
  repositoryIds,
  repositories,
  showDescription,
  showLanguage,
  excludeArchived,
  excludeForks,
  showMiniCharts,
  exportLayout,
  onCount,
  onRanking,
  onSelection,
  onRepositoryIds,
  onShowDescription,
  onShowLanguage,
  onExcludeArchived,
  onExcludeForks,
  onShowMiniCharts,
  onExportLayout,
}: {
  count: TopCount;
  ranking: TopRankingMetric;
  selection: TopSelectionMode;
  repositoryIds: number[];
  repositories: RepoOption[];
  showDescription: boolean;
  showLanguage: boolean;
  excludeArchived: boolean;
  excludeForks: boolean;
  showMiniCharts: boolean;
  exportLayout: TopExportLayout;
  onCount: (count: TopCount) => void;
  onRanking: (ranking: TopRankingMetric) => void;
  onSelection: (selection: TopSelectionMode) => void;
  onRepositoryIds: (ids: number[]) => void;
  onShowDescription: (value: boolean) => void;
  onShowLanguage: (value: boolean) => void;
  onExcludeArchived: (value: boolean) => void;
  onExcludeForks: (value: boolean) => void;
  onShowMiniCharts: (value: boolean) => void;
  onExportLayout: (layout: TopExportLayout) => void;
}) {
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

  return (
    <div className="space-y-4">
      <div className="space-y-2">
        <p className="text-sm font-medium text-foreground">Top count</p>
        <div
          className="inline-flex rounded-lg border bg-muted p-1"
          role="group"
          aria-label="Top count"
        >
          {COUNTS.map((item) => (
            <button
              key={item}
              type="button"
              className={cn(
                "rounded-md px-3 py-1.5 text-sm font-medium",
                count === item
                  ? "bg-card text-foreground shadow-xs"
                  : "text-muted-foreground hover:text-foreground",
              )}
              aria-pressed={count === item}
              onClick={() => onCount(item)}
            >
              Top {item}
            </button>
          ))}
        </div>
      </div>

      <div className="space-y-2">
        <label className="text-sm font-medium text-foreground" htmlFor="top-ranking">
          Ranking
        </label>
        <select
          id="top-ranking"
          className="w-full rounded-md border bg-card px-3 py-2 text-sm"
          value={ranking}
          onChange={(event) => onRanking(event.target.value as TopRankingMetric)}
          disabled={selection === "MANUAL"}
        >
          {RANKINGS.map((item) => (
            <option key={item.value} value={item.value}>
              {item.label}
            </option>
          ))}
        </select>
      </div>

      <div
        className="inline-flex rounded-lg border bg-muted p-1"
        role="group"
        aria-label="Selection mode"
      >
        {(
          [
            ["AUTO", "Automatic"],
            ["MANUAL", "Manual order"],
          ] as const
        ).map(([value, label]) => (
          <button
            key={value}
            type="button"
            className={cn(
              "rounded-md px-3 py-1.5 text-sm font-medium",
              selection === value
                ? "bg-card text-foreground shadow-xs"
                : "text-muted-foreground hover:text-foreground",
            )}
            aria-pressed={selection === value}
            onClick={() => onSelection(value)}
          >
            {label}
          </button>
        ))}
      </div>

      {selection === "MANUAL" && (
        <ul className="space-y-1 rounded-md border p-2" aria-label="Manual repository order">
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
      )}

      <div className="space-y-2">
        <label className="flex items-center gap-2 text-sm">
          <input
            type="checkbox"
            className="h-4 w-4 rounded border"
            checked={showDescription}
            onChange={(event) => onShowDescription(event.target.checked)}
          />
          Description
        </label>
        <label className="flex items-center gap-2 text-sm">
          <input
            type="checkbox"
            className="h-4 w-4 rounded border"
            checked={showLanguage}
            onChange={(event) => onShowLanguage(event.target.checked)}
          />
          Language
        </label>
        <label className="flex items-center gap-2 text-sm">
          <input
            type="checkbox"
            className="h-4 w-4 rounded border"
            checked={excludeArchived}
            onChange={(event) => onExcludeArchived(event.target.checked)}
          />
          Exclude archived
        </label>
        <label className="flex items-center gap-2 text-sm">
          <input
            type="checkbox"
            className="h-4 w-4 rounded border"
            checked={excludeForks}
            onChange={(event) => onExcludeForks(event.target.checked)}
          />
          Exclude forks
        </label>
        <label className="flex items-center gap-2 text-sm">
          <input
            type="checkbox"
            className="h-4 w-4 rounded border"
            checked={showMiniCharts}
            onChange={(event) => onShowMiniCharts(event.target.checked)}
          />
          Mini charts
        </label>
      </div>

      <div className="space-y-2">
        <p className="text-sm font-medium text-foreground">Export layout</p>
        <div
          className="inline-flex rounded-lg border bg-muted p-1"
          role="group"
          aria-label="Export layout"
        >
          {(
            [
              ["IMAGE", "Image"],
              ["TEXT", "Text + images"],
            ] as const
          ).map(([value, label]) => (
            <button
              key={value}
              type="button"
              className={cn(
                "rounded-md px-3 py-1.5 text-sm font-medium",
                exportLayout === value
                  ? "bg-card text-foreground shadow-xs"
                  : "text-muted-foreground hover:text-foreground",
              )}
              aria-pressed={exportLayout === value}
              onClick={() => onExportLayout(value)}
            >
              {label}
            </button>
          ))}
        </div>
      </div>
    </div>
  );
}
