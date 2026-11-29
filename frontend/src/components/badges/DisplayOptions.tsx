import type { BadgeFormat } from "../../lib/badges/types";
import { cn } from "../../lib/utils";

export function DisplayOptions({
  format,
  showChange,
  showMiniCharts,
  includeProfileViews,
  allowProfileViews = false,
  onFormat,
  onShowChange,
  onShowMiniCharts,
  onIncludeProfileViews,
}: {
  format: BadgeFormat;
  showChange: boolean;
  showMiniCharts: boolean;
  includeProfileViews?: boolean;
  allowProfileViews?: boolean;
  onFormat: (format: BadgeFormat) => void;
  onShowChange: (value: boolean) => void;
  onShowMiniCharts: (value: boolean) => void;
  onIncludeProfileViews?: (value: boolean) => void;
}) {
  return (
    <div className="space-y-3">
      <p className="text-sm font-medium text-foreground">Display</p>
      <div className="inline-flex rounded-lg border bg-muted p-1" role="group" aria-label="Format">
        {(
          [
            ["COMPACT", "Compact badge"],
            ["STATISTICS_CARD", "Statistics card"],
          ] as const
        ).map(([value, label]) => (
          <button
            key={value}
            type="button"
            className={cn(
              "rounded-md px-3 py-1.5 text-sm font-medium",
              format === value
                ? "bg-card text-foreground shadow-xs"
                : "text-muted-foreground hover:text-foreground",
            )}
            aria-pressed={format === value}
            onClick={() => onFormat(value)}
          >
            {label}
          </button>
        ))}
      </div>
      <label className="flex items-center gap-2 text-sm text-foreground">
        <input
          type="checkbox"
          className="h-4 w-4 rounded border"
          checked={showChange}
          onChange={(event) => onShowChange(event.target.checked)}
        />
        Show change
      </label>
      {format === "STATISTICS_CARD" && (
        <label className="flex items-center gap-2 text-sm text-foreground">
          <input
            type="checkbox"
            className="h-4 w-4 rounded border"
            checked={showMiniCharts}
            onChange={(event) => onShowMiniCharts(event.target.checked)}
          />
          Mini charts
        </label>
      )}
      {allowProfileViews && onIncludeProfileViews && (
        <label className="flex items-center gap-2 text-sm text-foreground">
          <input
            type="checkbox"
            className="h-4 w-4 rounded border"
            checked={includeProfileViews ?? false}
            onChange={(event) => onIncludeProfileViews(event.target.checked)}
          />
          Include Profile views
        </label>
      )}
    </div>
  );
}
