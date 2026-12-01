import { METRIC_LABELS, TOP_TRAFFIC_METRICS } from "../../lib/badges/config";
import type { BadgeMetric } from "../../lib/badges/types";
import { SegmentedGroup, SegmentedOption } from "./segmented";

const TRAFFIC_METRICS: readonly BadgeMetric[] = [...TOP_TRAFFIC_METRICS];
const TRAFFIC_SET = new Set<BadgeMetric>(TRAFFIC_METRICS);

export function TrafficMetricGroup({
  isSelected,
  onPick,
  isDisabled,
  metrics = TRAFFIC_METRICS,
}: {
  isSelected: (metric: BadgeMetric) => boolean;
  onPick: (metric: BadgeMetric) => void;
  isDisabled?: (metric: BadgeMetric) => boolean;
  metrics?: readonly BadgeMetric[];
}) {
  const available = metrics.filter((metric) => TRAFFIC_SET.has(metric));
  if (available.length === 0) {
    return null;
  }
  return (
    <div className="space-y-2">
      <p className="text-xs text-muted-foreground">Traffic:</p>
      <SegmentedGroup label="Traffic metrics">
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
