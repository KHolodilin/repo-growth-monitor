import type { TopCount } from "../../lib/badges/types";
import { SegmentedGroup, SegmentedOption } from "./segmented";

const PREFERRED_COUNTS: TopCount[] = [3, 5, 10];

/** Whether a Top count is one of the legacy values kept for older saved Top repositories. */
export function isLegacyTopCount(count: number): boolean {
  return count === 4 || count === 6;
}

/**
 * Shared Top count control. Offers 3 / 5 / 10; legacy 4 / 6 appear only when `allowLegacy` is set
 * and the current value is one of them.
 */
export function TopCountSelector({
  count,
  onCount,
  allowLegacy = false,
}: {
  count: number;
  onCount: (count: TopCount) => void;
  allowLegacy?: boolean;
}) {
  const options: TopCount[] =
    allowLegacy && isLegacyTopCount(count)
      ? [...PREFERRED_COUNTS, count as TopCount]
      : PREFERRED_COUNTS;

  return (
    <div className="space-y-2">
      <p className="text-sm font-medium text-foreground">Top count</p>
      <SegmentedGroup label="Top count">
        {options.map((item) => (
          <SegmentedOption key={item} selected={count === item} onClick={() => onCount(item)}>
            {isLegacyTopCount(item) ? `Legacy: Top ${item}` : String(item)}
          </SegmentedOption>
        ))}
      </SegmentedGroup>
    </div>
  );
}
