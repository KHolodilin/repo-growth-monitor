import type { BadgeMetric, PortfolioGrowthMode } from "../../lib/badges/types";
import { REPOSITORY_METRICS } from "../../lib/badges/config";
import { MetricSelector } from "./MetricSelector";
import { SegmentedGroup, SegmentedOption, ToggleRow } from "./segmented";

export function PortfolioGrowthChartOptions({
  metric,
  mode,
  showOwner,
  onMetric,
  onMode,
  onShowOwner,
}: {
  metric: BadgeMetric;
  mode: PortfolioGrowthMode;
  showOwner: boolean;
  onMetric: (metric: BadgeMetric) => void;
  onMode: (mode: PortfolioGrowthMode) => void;
  onShowOwner: (value: boolean) => void;
}) {
  return (
    <div className="space-y-4">
      <MetricSelector
        mode="single"
        label="Metric"
        value={metric}
        available={[...REPOSITORY_METRICS]}
        onChange={onMetric}
      />
      <div className="space-y-2">
        <p className="text-sm font-medium text-foreground">Chart mode</p>
        <SegmentedGroup label="Portfolio growth mode">
          <SegmentedOption selected={mode === "TOTAL_STARS"} onClick={() => onMode("TOTAL_STARS")}>
            Total over time
          </SegmentedOption>
          <SegmentedOption
            selected={mode === "STARS_GAINED_PER_DAY"}
            onClick={() => onMode("STARS_GAINED_PER_DAY")}
          >
            Gained per day
          </SegmentedOption>
        </SegmentedGroup>
        <p className="text-xs text-muted-foreground">All publishable tracked repositories</p>
      </div>
      <ToggleRow label="Show owner" checked={showOwner} onChange={onShowOwner} />
    </div>
  );
}
