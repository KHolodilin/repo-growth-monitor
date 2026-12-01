import { BADGE_PERIODS, type BadgePeriod } from "../../lib/badges/types";
import { SegmentedGroup, SegmentedOption } from "./segmented";

const PERIOD_LABELS: Record<BadgePeriod, string> = {
  "7d": "7d",
  "30d": "30d",
  "90d": "90d",
  "1y": "1y",
  all: "All time",
};

export function PeriodSelector({
  period,
  onPeriod,
  disabled = false,
  caption,
}: {
  period: BadgePeriod;
  onPeriod: (period: BadgePeriod) => void;
  disabled?: boolean;
  caption?: string | null;
}) {
  return (
    <div className="space-y-2">
      <p className="text-sm font-medium text-foreground">Period</p>
      <SegmentedGroup label="Badge period">
        {BADGE_PERIODS.map((item) => (
          <SegmentedOption
            key={item}
            selected={period === item}
            disabled={disabled}
            onClick={() => onPeriod(item)}
          >
            {PERIOD_LABELS[item]}
          </SegmentedOption>
        ))}
      </SegmentedGroup>
      {caption && <p className="text-xs text-muted-foreground">{caption}</p>}
      {disabled && !caption && (
        <p className="text-xs text-muted-foreground">Current totals do not depend on period.</p>
      )}
    </div>
  );
}
