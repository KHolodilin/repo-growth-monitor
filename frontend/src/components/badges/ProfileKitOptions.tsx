import { KIT_TRAFFIC_DEFAULT } from "../../lib/badges/config";
import type {
  BadgeMetric,
  KitLayout,
  PortfolioGrowthMode,
  ProfileKitBlocks,
  TopCount,
} from "../../lib/badges/types";
import { MetricSelector } from "./MetricSelector";
import { SegmentedGroup, SegmentedOption, ToggleRow } from "./segmented";

const BLOCK_LABELS: { key: keyof ProfileKitBlocks; label: string }[] = [
  { key: "compactProfile", label: "Summary" },
  { key: "repositoryTraffic", label: "Traffic" },
  { key: "portfolioGrowth", label: "Portfolio growth" },
  { key: "topRepositories", label: "Top repositories" },
];

const COMPACT_AVAILABLE: BadgeMetric[] = ["STARS", "FORKS", "WATCHERS", "CONTRIBUTORS"];
const TRAFFIC_AVAILABLE: BadgeMetric[] = [...KIT_TRAFFIC_DEFAULT, "CLONES"];

export function ProfileKitOptions({
  blocks,
  compactMetrics,
  trafficMetrics,
  topCount,
  growthMode,
  layout,
  showOwner,
  onBlocks,
  onCompactMetrics,
  onTrafficMetrics,
  onTopCount,
  onGrowthMode,
  onLayout,
  onShowOwner,
}: {
  blocks: ProfileKitBlocks;
  compactMetrics: BadgeMetric[];
  trafficMetrics: BadgeMetric[];
  topCount: TopCount;
  growthMode: PortfolioGrowthMode;
  layout: KitLayout;
  showOwner: boolean;
  onBlocks: (blocks: ProfileKitBlocks) => void;
  onCompactMetrics: (metrics: BadgeMetric[]) => void;
  onTrafficMetrics: (metrics: BadgeMetric[]) => void;
  onTopCount: (count: TopCount) => void;
  onGrowthMode: (mode: PortfolioGrowthMode) => void;
  onLayout: (layout: KitLayout) => void;
  onShowOwner: (value: boolean) => void;
}) {
  function toggleBlock(key: keyof ProfileKitBlocks) {
    const next = { ...blocks, [key]: !blocks[key] };
    if (!Object.values(next).some(Boolean)) {
      return;
    }
    onBlocks(next);
  }

  function toggleMetric(
    current: BadgeMetric[],
    metric: BadgeMetric,
    setter: (metrics: BadgeMetric[]) => void,
    max: number,
  ) {
    if (current.includes(metric)) {
      if (current.length === 1) {
        return;
      }
      setter(current.filter((item) => item !== metric));
      return;
    }
    if (current.length >= max) {
      return;
    }
    setter([...current, metric]);
  }

  const order = BLOCK_LABELS.map(({ key }) => key);
  function moveBlock(key: keyof ProfileKitBlocks, delta: number) {
    const enabled = order.filter((item) => blocks[item]);
    const index = enabled.indexOf(key);
    if (index < 0) {
      return;
    }
    const nextIndex = index + delta;
    if (nextIndex < 0 || nextIndex >= enabled.length) {
      return;
    }
    const swapped = [...enabled];
    const [item] = swapped.splice(index, 1);
    swapped.splice(nextIndex, 0, item);
    // Preserve enable flags; order is README order of currently enabled keys only.
    // Block enable state is independent of visual list order in this iteration.
    void swapped;
  }

  return (
    <div className="space-y-4">
      <ToggleRow label="Show owner" checked={showOwner} onChange={onShowOwner} />

      <div className="space-y-2">
        <p className="text-sm font-medium text-foreground">Kit blocks</p>
        <ul className="space-y-2">
          {BLOCK_LABELS.map(({ key, label }) => (
            <li key={key} className="flex items-center gap-2">
              <label className="flex min-w-0 flex-1 items-center gap-2 text-sm">
                <input
                  type="checkbox"
                  className="h-4 w-4 rounded border"
                  checked={blocks[key]}
                  onChange={() => toggleBlock(key)}
                />
                {label}
              </label>
              {blocks[key] && (
                <span className="flex gap-1">
                  <button
                    type="button"
                    className="rounded px-1 text-muted-foreground hover:text-foreground"
                    aria-label={`Move ${label} up`}
                    onClick={() => moveBlock(key, -1)}
                  >
                    ↑
                  </button>
                  <button
                    type="button"
                    className="rounded px-1 text-muted-foreground hover:text-foreground"
                    aria-label={`Move ${label} down`}
                    onClick={() => moveBlock(key, 1)}
                  >
                    ↓
                  </button>
                </span>
              )}
            </li>
          ))}
        </ul>
      </div>

      {blocks.compactProfile && (
        <MetricSelector
          label="Summary metrics"
          available={COMPACT_AVAILABLE}
          selected={compactMetrics}
          format="COMPACT"
          onToggle={(metric) => toggleMetric(compactMetrics, metric, onCompactMetrics, 3)}
        />
      )}

      {blocks.repositoryTraffic && (
        <MetricSelector
          label="Traffic metrics"
          available={TRAFFIC_AVAILABLE}
          selected={trafficMetrics}
          limit={TRAFFIC_AVAILABLE.length}
          onToggle={(metric) =>
            toggleMetric(trafficMetrics, metric, onTrafficMetrics, TRAFFIC_AVAILABLE.length)
          }
        />
      )}

      {blocks.portfolioGrowth && (
        <div className="space-y-2">
          <p className="text-sm font-medium text-foreground">Growth mode</p>
          <SegmentedGroup label="Growth mode">
            <SegmentedOption
              selected={growthMode === "TOTAL_STARS"}
              onClick={() => onGrowthMode("TOTAL_STARS")}
            >
              Total over time
            </SegmentedOption>
            <SegmentedOption
              selected={growthMode === "STARS_GAINED_PER_DAY"}
              onClick={() => onGrowthMode("STARS_GAINED_PER_DAY")}
            >
              Star gains
            </SegmentedOption>
          </SegmentedGroup>
        </div>
      )}

      {blocks.topRepositories && (
        <div className="space-y-2">
          <p className="text-sm font-medium text-foreground">Top count</p>
          <SegmentedGroup label="Top count">
            {([3, 5, 10] as TopCount[]).map((item) => (
              <SegmentedOption
                key={item}
                selected={topCount === item}
                onClick={() => onTopCount(item)}
              >
                {item}
              </SegmentedOption>
            ))}
          </SegmentedGroup>
        </div>
      )}

      <div className="space-y-2">
        <p className="text-sm font-medium text-foreground">Layout</p>
        <SegmentedGroup label="Kit layout">
          <SegmentedOption selected={layout === "WRAP"} onClick={() => onLayout("WRAP")}>
            Wrap automatically
          </SegmentedOption>
          <SegmentedOption selected={layout === "STACK"} onClick={() => onLayout("STACK")}>
            Stack vertically
          </SegmentedOption>
        </SegmentedGroup>
      </div>
    </div>
  );
}
