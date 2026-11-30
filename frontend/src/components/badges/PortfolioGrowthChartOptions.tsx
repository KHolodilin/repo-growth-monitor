import type { PortfolioGrowthMode } from "../../lib/badges/types";
import { SegmentedGroup, SegmentedOption, ToggleRow } from "./segmented";

export function PortfolioGrowthChartOptions({
  mode,
  showOwner,
  onMode,
  onShowOwner,
}: {
  mode: PortfolioGrowthMode;
  showOwner: boolean;
  onMode: (mode: PortfolioGrowthMode) => void;
  onShowOwner: (value: boolean) => void;
}) {
  return (
    <div className="space-y-4">
      <div className="space-y-2">
        <p className="text-sm font-medium text-foreground">Chart mode</p>
        <SegmentedGroup label="Portfolio growth mode">
          <SegmentedOption
            selected={mode === "TOTAL_STARS"}
            onClick={() => onMode("TOTAL_STARS")}
          >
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
