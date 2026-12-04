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
      className="inline-flex w-fit max-w-full flex-wrap self-start rounded-lg border bg-muted p-1"
      role="tablist"
      aria-label="Badge type"
    >
      {BADGE_UI_TYPES.map((type) => {
        const selected = value === type;
        return (
          <button
            key={type}
            type="button"
            role="tab"
            aria-selected={selected}
            className={cn(
              "rounded-md px-3 py-1.5 text-sm font-medium whitespace-nowrap",
              selected
                ? "bg-card text-foreground shadow-xs"
                : "text-muted-foreground hover:text-foreground",
            )}
            onClick={() => onChange(type)}
          >
            {BADGE_TYPE_LABELS[type]}
          </button>
        );
      })}
    </div>
  );
}
