import type { BadgePeriod, PortfolioGrowthMode } from "../../lib/badges/types";
import { SegmentedGroup, SegmentedOption } from "./segmented";

/** Kept for tests / callers that need the grouping label without rendering it. */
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
  mode,
  onMode,
}: {
  mode: PortfolioGrowthMode;
  onMode: (mode: PortfolioGrowthMode) => void;
}) {
  return (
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
    </div>
  );
}
