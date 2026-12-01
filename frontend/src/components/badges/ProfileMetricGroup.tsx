import { METRIC_LABELS } from "../../lib/badges/config";
import type { BadgeMetric } from "../../lib/badges/types";
import { SegmentedGroup, SegmentedOption } from "./segmented";

const PROFILE_EXTRA_METRICS = ["PROFILE_VIEWS", "REPOSITORIES"] as const;
const PROFILE_EXTRA_SET = new Set<BadgeMetric>(PROFILE_EXTRA_METRICS);

export function ProfileMetricGroup({
  isSelected,
  onPick,
  isDisabled,
  metrics = PROFILE_EXTRA_METRICS,
}: {
  isSelected: (metric: BadgeMetric) => boolean;
  onPick: (metric: BadgeMetric) => void;
  isDisabled?: (metric: BadgeMetric) => boolean;
  metrics?: readonly BadgeMetric[];
}) {
  const available = metrics.filter((metric) => PROFILE_EXTRA_SET.has(metric));
  if (available.length === 0) {
    return null;
  }
  return (
    <div className="space-y-2">
      <p className="text-xs text-muted-foreground">Profile:</p>
      <SegmentedGroup label="Profile metrics">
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
