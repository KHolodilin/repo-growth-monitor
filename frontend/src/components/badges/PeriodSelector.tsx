import { BADGE_PERIODS, type BadgePeriod } from "../../lib/badges/types";
import { cn } from "../../lib/utils";

export function PeriodSelector({
  period,
  onPeriod,
}: {
  period: BadgePeriod;
  onPeriod: (period: BadgePeriod) => void;
}) {
  return (
    <div className="space-y-2">
      <p className="text-sm font-medium text-foreground">Period</p>
      <div
        className="inline-flex max-w-full flex-wrap rounded-lg border bg-muted p-1"
        role="group"
        aria-label="Badge period"
      >
        {BADGE_PERIODS.map((item) => (
          <button
            key={item}
            type="button"
            className={cn(
              "rounded-md px-3 py-1.5 text-sm font-medium",
              period === item
                ? "bg-card text-foreground shadow-xs"
                : "text-muted-foreground hover:text-foreground",
            )}
            aria-pressed={period === item}
            onClick={() => onPeriod(item)}
          >
            {item}
          </button>
        ))}
      </div>
    </div>
  );
}
