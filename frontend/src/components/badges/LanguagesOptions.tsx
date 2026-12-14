import type { LanguagesTopCount } from "../../lib/badges/types";
import { ToggleRow } from "./segmented";
import { TopCountSelector } from "./TopCountSelector";

export function LanguagesOptions({
  count,
  showOwner,
  onCount,
  onShowOwner,
}: {
  count: LanguagesTopCount;
  showOwner: boolean;
  onCount: (count: LanguagesTopCount) => void;
  onShowOwner: (value: boolean) => void;
}) {
  return (
    <div className="space-y-4">
      <TopCountSelector
        count={count}
        onCount={(next) => {
          if (next === 3 || next === 5 || next === 10) {
            onCount(next);
          }
        }}
      />
      <p className="text-sm text-muted-foreground">
        Languages are ranked automatically by code volume across your public repositories. The rest
        is grouped as Other.
      </p>
      <ToggleRow label="Show owner" checked={showOwner} onChange={onShowOwner} />
    </div>
  );
}
