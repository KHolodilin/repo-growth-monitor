import { BADGE_THEMES, type BadgeTheme } from "../../lib/badges/types";
import { SegmentedGroup, SegmentedOption } from "./segmented";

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
    <div className="flex flex-col gap-2">
      <p className="text-sm font-medium text-foreground">Theme</p>
      <SegmentedGroup label="Badge theme">
        {BADGE_THEMES.map((item) => (
          <SegmentedOption key={item} selected={theme === item} onClick={() => onTheme(item)}>
            {THEME_LABELS[item]}
          </SegmentedOption>
        ))}
      </SegmentedGroup>
      {theme === "AUTO" && (
        <p className="text-xs text-muted-foreground">
          Auto uses GitHub README picture markup for light and dark themes.
        </p>
      )}
    </div>
  );
}
