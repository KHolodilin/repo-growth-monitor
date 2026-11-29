import { KIT_TRAFFIC_DEFAULT } from "../../lib/badges/config";
import type {
  BadgeMetric,
  PortfolioGrowthMode,
  ProfileKitBlocks,
  TopCount,
} from "../../lib/badges/types";
import { cn } from "../../lib/utils";
import { MetricSelector } from "./MetricSelector";

const BLOCK_LABELS: { key: keyof ProfileKitBlocks; label: string }[] = [
  { key: "compactProfile", label: "Compact profile" },
  { key: "repositoryTraffic", label: "Repository traffic" },
  { key: "portfolioGrowth", label: "Portfolio growth chart" },
  { key: "topRepositories", label: "Top repositories" },
];

const COMPACT_AVAILABLE: BadgeMetric[] = [
  "STARS",
  "FORKS",
  "WATCHERS",
  "CONTRIBUTORS",
  "REPOSITORIES",
  "PROFILE_VIEWS",
];
const TRAFFIC_AVAILABLE: BadgeMetric[] = [...KIT_TRAFFIC_DEFAULT];

export function ProfileKitOptions({
  blocks,
  compactMetrics,
  trafficMetrics,
  topCount,
  growthMode,
  onBlocks,
  onCompactMetrics,
  onTrafficMetrics,
  onTopCount,
  onGrowthMode,
}: {
  blocks: ProfileKitBlocks;
  compactMetrics: BadgeMetric[];
  trafficMetrics: BadgeMetric[];
  topCount: TopCount;
  growthMode: PortfolioGrowthMode;
  onBlocks: (blocks: ProfileKitBlocks) => void;
  onCompactMetrics: (metrics: BadgeMetric[]) => void;
  onTrafficMetrics: (metrics: BadgeMetric[]) => void;
  onTopCount: (count: TopCount) => void;
  onGrowthMode: (mode: PortfolioGrowthMode) => void;
}) {
  function toggleBlock(key: keyof ProfileKitBlocks) {
    onBlocks({ ...blocks, [key]: !blocks[key] });
  }

  function toggleMetric(
    current: BadgeMetric[],
    metric: BadgeMetric,
    setter: (metrics: BadgeMetric[]) => void,
  ) {
    if (current.includes(metric)) {
      if (current.length === 1) {
        return;
      }
      setter(current.filter((item) => item !== metric));
      return;
    }
    setter([...current, metric]);
  }

  return (
    <div className="space-y-4">
      <div className="space-y-2">
        <p className="text-sm font-medium text-foreground">Kit blocks</p>
        <ul className="space-y-2">
          {BLOCK_LABELS.map(({ key, label }) => (
            <li key={key}>
              <label className="flex items-center gap-2 text-sm">
                <input
                  type="checkbox"
                  className="h-4 w-4 rounded border"
                  checked={blocks[key]}
                  onChange={() => toggleBlock(key)}
                />
                {label}
              </label>
            </li>
          ))}
        </ul>
      </div>

      {blocks.compactProfile && (
        <MetricSelector
          label="Compact metrics"
          available={COMPACT_AVAILABLE}
          selected={compactMetrics}
          format="COMPACT"
          onToggle={(metric) => toggleMetric(compactMetrics, metric, onCompactMetrics)}
        />
      )}

      {blocks.repositoryTraffic && (
        <MetricSelector
          label="Traffic metrics"
          available={TRAFFIC_AVAILABLE}
          selected={trafficMetrics}
          onToggle={(metric) => toggleMetric(trafficMetrics, metric, onTrafficMetrics)}
        />
      )}

      {blocks.portfolioGrowth && (
        <div className="space-y-2">
          <p className="text-sm font-medium text-foreground">Growth mode</p>
          <div className="inline-flex flex-wrap rounded-lg border bg-muted p-1" role="group">
            {(
              [
                ["TOTAL_STARS", "Total stars"],
                ["STARS_GAINED_PER_DAY", "Gained per day"],
              ] as const
            ).map(([value, label]) => (
              <button
                key={value}
                type="button"
                className={cn(
                  "rounded-md px-3 py-1.5 text-sm font-medium",
                  growthMode === value
                    ? "bg-card text-foreground shadow-xs"
                    : "text-muted-foreground hover:text-foreground",
                )}
                aria-pressed={growthMode === value}
                onClick={() => onGrowthMode(value)}
              >
                {label}
              </button>
            ))}
          </div>
        </div>
      )}

      {blocks.topRepositories && (
        <div className="space-y-2">
          <p className="text-sm font-medium text-foreground">Top count</p>
          <div className="inline-flex rounded-lg border bg-muted p-1" role="group">
            {([4, 6, 10] as TopCount[]).map((item) => (
              <button
                key={item}
                type="button"
                className={cn(
                  "rounded-md px-3 py-1.5 text-sm font-medium",
                  topCount === item
                    ? "bg-card text-foreground shadow-xs"
                    : "text-muted-foreground hover:text-foreground",
                )}
                aria-pressed={topCount === item}
                onClick={() => onTopCount(item)}
              >
                Top {item}
              </button>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}
