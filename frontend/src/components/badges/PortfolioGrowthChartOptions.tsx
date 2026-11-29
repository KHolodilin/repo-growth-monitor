import type { PortfolioGrowthMode } from "../../lib/badges/types";
import { cn } from "../../lib/utils";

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
      <div
        className="flex max-w-full flex-wrap gap-1 rounded-lg border bg-muted p-1"
        role="group"
        aria-label="Portfolio growth mode"
      >
        {(
          [
            ["TOTAL_STARS", "Total stars over time"],
            ["STARS_GAINED_PER_DAY", "Stars gained per day"],
          ] as const
        ).map(([value, label]) => (
          <button
            key={value}
            type="button"
            className={cn(
              "rounded-md px-3 py-1.5 text-sm font-medium",
              mode === value
                ? "bg-card text-foreground shadow-xs"
                : "text-muted-foreground hover:text-foreground",
            )}
            aria-pressed={mode === value}
            onClick={() => onMode(value)}
          >
            {label}
          </button>
        ))}
      </div>
      <p className="text-xs text-muted-foreground">
        Uses all publishable tracked repositories for this owner. Not switchable to a single
        repository.
      </p>
    </div>
  );
}
