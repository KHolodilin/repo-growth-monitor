import { METRIC_LABELS, TOP_STATS_METRICS } from "../../lib/badges/config";
import type { BadgeMetric } from "../../lib/badges/types";
import { SegmentedGroup, SegmentedOption } from "./segmented";

const STATS_METRICS: readonly BadgeMetric[] = [...TOP_STATS_METRICS];
const STATS_SET = new Set<BadgeMetric>(STATS_METRICS);

export function RepositoryStatsMetricGroup({
  isSelected,
  onPick,
  isDisabled,
  metrics = STATS_METRICS,
}: {
  isSelected: (metric: BadgeMetric) => boolean;
  onPick: (metric: BadgeMetric) => void;
  isDisabled?: (metric: BadgeMetric) => boolean;
  metrics?: readonly BadgeMetric[];
}) {
  const available = metrics.filter((metric) => STATS_SET.has(metric));
  if (available.length === 0) {
    return null;
  }
  return (
    <div className="space-y-2">
      <p className="text-xs text-muted-foreground">Repository stats:</p>
      <SegmentedGroup label="Repository stats">
        {available.map((metric) => {
          const disabled = isDisabled?.(metric) ?? false;
          return (
            <SegmentedOption
              key={metric}
              selected={isSelected(metric)}
              disabled={disabled}
              onClick={() => onPick(metric)}
            >
              {METRIC_LABELS[metric]}
            </SegmentedOption>
          );
        })}
      </SegmentedGroup>
    </div>
  );
}
