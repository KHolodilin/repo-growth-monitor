import { METRIC_LABELS } from "../../lib/badges/config";
import type { BadgeFormat, BadgeMetric } from "../../lib/badges/types";
import { cn } from "../../lib/utils";

export function MetricSelector({
  available,
  selected,
  format,
  onToggle,
  label = "Metrics",
}: {
  available: BadgeMetric[];
  selected: BadgeMetric[];
  format?: BadgeFormat;
  onToggle: (metric: BadgeMetric) => void;
  label?: string;
}) {
  const multiHint = format === "COMPACT" && selected.length > 1;

  return (
    <div className="space-y-2">
      <p className="text-sm font-medium text-foreground">{label}</p>
      <div className="flex flex-wrap gap-2" role="group" aria-label={label}>
        {available.map((metric) => {
          const active = selected.includes(metric);
          return (
            <button
              key={metric}
              type="button"
              className={cn(
                "rounded-md border px-3 py-1.5 text-sm font-medium",
                active
                  ? "border-primary bg-primary/10 text-foreground"
                  : "border-transparent bg-muted text-muted-foreground hover:text-foreground",
              )}
              aria-pressed={active}
              onClick={() => onToggle(metric)}
            >
              {METRIC_LABELS[metric]}
            </button>
          );
        })}
      </div>
      {multiHint && (
        <p className="text-xs text-muted-foreground">
          Compact badge will show {selected.length} metrics in one image.
        </p>
      )}
    </div>
  );
}
