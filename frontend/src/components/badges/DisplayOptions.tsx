import type { BadgeFormat } from "../../lib/badges/types";
import { SegmentedGroup, SegmentedOption } from "./segmented";

export function DisplayOptions({
  format,
  onFormat,
}: {
  format: BadgeFormat;
  onFormat: (format: BadgeFormat) => void;
}) {
  return (
    <div className="space-y-2">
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
    </div>
  );
}
