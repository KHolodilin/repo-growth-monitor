import { BADGE_THEMES, type BadgeTheme } from "../../lib/badges/types";
import { cn } from "../../lib/utils";

const THEME_LABELS: Record<BadgeTheme, string> = {
  LIGHT: "Light",
  DARK: "Dark",
  AUTO: "Auto",
};

export function ThemeSelector({
  theme,
  onTheme,
}: {
  theme: BadgeTheme;
  onTheme: (theme: BadgeTheme) => void;
}) {
  return (
    <div className="space-y-2">
      <p className="text-sm font-medium text-foreground">Theme</p>
      <div
        className="inline-flex max-w-full rounded-lg border bg-muted p-1"
        role="group"
        aria-label="Badge theme"
      >
        {BADGE_THEMES.map((item) => (
          <button
            key={item}
            type="button"
            className={cn(
              "rounded-md px-3 py-1.5 text-sm font-medium",
              theme === item
                ? "bg-card text-foreground shadow-xs"
                : "text-muted-foreground hover:text-foreground",
            )}
            aria-pressed={theme === item}
            onClick={() => onTheme(item)}
          >
            {THEME_LABELS[item]}
          </button>
        ))}
      </div>
      {theme === "AUTO" && (
        <p className="text-xs text-muted-foreground">
          Auto uses GitHub README picture markup for light and dark themes.
        </p>
      )}
    </div>
  );
}
