import type { BadgePeriod, PortfolioGrowthMode } from "../../lib/badges/types";
import { SegmentedGroup, SegmentedOption, ToggleRow } from "./segmented";

export function portfolioGroupingCaption(
  period: BadgePeriod,
  mode: PortfolioGrowthMode,
): "Daily" | "Weekly" | "Monthly" {
  if (mode === "STARS_GAINED_PER_DAY") {
    if (period === "7d" || period === "30d") {
      return "Daily";
    }
    if (period === "90d") {
      return "Weekly";
    }
    return "Monthly";
  }
  if (period === "1y") {
    return "Weekly";
  }
  if (period === "all") {
    return "Monthly";
  }
  return "Daily";
}

export function PortfolioGrowthChartOptions({
  period,
  mode,
  showOwner,
  onMode,
  onShowOwner,
}: {
  period: BadgePeriod;
  mode: PortfolioGrowthMode;
  showOwner: boolean;
  onMode: (mode: PortfolioGrowthMode) => void;
  onShowOwner: (value: boolean) => void;
}) {
  const grouping = portfolioGroupingCaption(period, mode);
  return (
    <div className="space-y-4">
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
            Star gains
          </SegmentedOption>
        </SegmentedGroup>
        <p className="text-xs text-muted-foreground">{grouping}</p>
        <p className="text-xs text-muted-foreground">
          All publishable tracked repositories · Stars
        </p>
      </div>
      <ToggleRow label="Show owner" checked={showOwner} onChange={onShowOwner} />
    </div>
  );
}
