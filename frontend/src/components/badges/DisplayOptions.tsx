import type { BadgeFormat } from "../../lib/badges/types";
import { SegmentedGroup, SegmentedOption, ToggleRow } from "./segmented";

export function DisplayOptions({
  format,
  showChange,
  showMiniCharts,
  onFormat,
  onShowChange,
  onShowMiniCharts,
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
      <SegmentedGroup label="Format">
        <SegmentedOption selected={format === "COMPACT"} onClick={() => onFormat("COMPACT")}>
          Compact badge
        </SegmentedOption>
        <SegmentedOption
          selected={format === "STATISTICS_CARD"}
          onClick={() => onFormat("STATISTICS_CARD")}
        >
          Statistics card
        </SegmentedOption>
      </SegmentedGroup>
      <ToggleRow label="Show change" checked={showChange} onChange={onShowChange} />
      {format === "STATISTICS_CARD" && (
        <ToggleRow label="Mini charts" checked={showMiniCharts} onChange={onShowMiniCharts} />
      )}
    </div>
  );
}
