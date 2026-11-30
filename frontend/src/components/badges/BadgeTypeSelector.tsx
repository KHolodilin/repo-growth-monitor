import { BADGE_TYPE_LABELS } from "../../lib/badges/config";
import { BADGE_UI_TYPES, type BadgeUiType } from "../../lib/badges/prefs";
import { cn } from "../../lib/utils";

export function BadgeTypeSelector({
  value,
  onChange,
}: {
  value: BadgeUiType;
  onChange: (type: BadgeUiType) => void;
}) {
  return (
    <div
      className="flex max-w-full flex-wrap gap-1 rounded-lg border bg-muted p-1"
      role="tablist"
      aria-label="Badge type"
    >
      {BADGE_UI_TYPES.map((type) => (
        <button
          key={type}
          type="button"
          role="tab"
          aria-selected={value === type}
          className={cn(
            "rounded-md px-3 py-1.5 text-sm font-medium",
            value === type
              ? "bg-card text-foreground shadow-xs"
              : "text-muted-foreground hover:text-foreground",
          )}
          onClick={() => onChange(type)}
        >
          {BADGE_TYPE_LABELS[type]}
        </button>
      ))}
    </div>
  );
}
