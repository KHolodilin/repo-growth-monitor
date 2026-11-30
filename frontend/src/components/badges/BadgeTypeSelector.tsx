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
      className="flex max-w-full gap-0 border-b border-border"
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
              "-mb-px border-b-2 px-3 py-2.5 text-sm font-medium whitespace-nowrap sm:px-4",
              selected
                ? "border-primary text-[#1e40af]"
                : "border-transparent text-muted-foreground hover:text-foreground",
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
