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
  previewAs,
  onPreviewAs,
}: {
  theme: BadgeTheme;
  onTheme: (theme: BadgeTheme) => void;
  previewAs?: "LIGHT" | "DARK";
  onPreviewAs?: (theme: "LIGHT" | "DARK") => void;
}) {
  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm font-medium text-foreground">Theme</p>
        <p className="text-xs text-muted-foreground">README width: 360 px</p>
      </div>
      <SegmentedGroup label="Badge theme">
        {BADGE_THEMES.map((item) => (
          <SegmentedOption key={item} selected={theme === item} onClick={() => onTheme(item)}>
            {THEME_LABELS[item]}
          </SegmentedOption>
        ))}
      </SegmentedGroup>
      {theme === "AUTO" && (
        <div className="space-y-2">
          <p className="text-xs text-muted-foreground">
            Auto uses GitHub README picture markup for light and dark themes.
          </p>
          {onPreviewAs && previewAs && (
            <SegmentedGroup label="View as">
              <SegmentedOption
                selected={previewAs === "LIGHT"}
                onClick={() => onPreviewAs("LIGHT")}
              >
                View as Light
              </SegmentedOption>
              <SegmentedOption selected={previewAs === "DARK"} onClick={() => onPreviewAs("DARK")}>
                View as Dark
              </SegmentedOption>
            </SegmentedGroup>
          )}
        </div>
      )}
    </div>
  );
}
