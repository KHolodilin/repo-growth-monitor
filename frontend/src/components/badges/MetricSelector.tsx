import { METRIC_LABELS } from "../../lib/badges/config";
import type { BadgeFormat, BadgeMetric } from "../../lib/badges/types";
import { cn } from "../../lib/utils";

export function MetricSelector({
  available,
  selected,
  format,
  onToggle,
  label = "Metrics",
  limit,
}: {
  available: BadgeMetric[];
  selected: BadgeMetric[];
  format?: BadgeFormat;
  onToggle: (metric: BadgeMetric) => void;
  label?: string;
  limit?: number;
}) {
  const max = limit ?? (format === "COMPACT" ? 3 : 4);
  const atLimit = selected.length >= max;

  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <p className="text-sm font-medium text-foreground">{label}</p>
        <p className="text-xs text-muted-foreground">
          Selected {selected.length} of {max}
        </p>
      </div>
      <div className="flex flex-wrap gap-2" role="group" aria-label={label}>
        {available.map((metric) => {
          const active = selected.includes(metric);
          const disabled = !active && atLimit;
          return (
            <button
              key={metric}
              type="button"
              disabled={disabled}
              title={disabled ? `Maximum ${max} metrics for this format` : undefined}
              className={cn(
                "rounded-full border px-3 py-1.5 text-sm font-medium",
                active
                  ? "border-primary bg-primary/15 text-primary"
                  : "border-border bg-card text-muted-foreground hover:text-foreground",
                disabled && "opacity-50",
              )}
              aria-pressed={active}
              onClick={() => onToggle(metric)}
            >
              {METRIC_LABELS[metric]}
            </button>
          );
        })}
      </div>
    </div>
  );
}
