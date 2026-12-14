import type { ReactNode } from "react";
import type { BadgeFormat, BadgeMetric } from "../../lib/badges/types";
import { ProfileMetricGroup } from "./ProfileMetricGroup";
import { RepositoryStatsMetricGroup } from "./RepositoryStatsMetricGroup";
import { TrafficMetricGroup } from "./TrafficMetricGroup";

type MultiProps = {
  mode?: "multi";
  available: BadgeMetric[];
  selected: BadgeMetric[];
  format?: BadgeFormat;
  onToggle: (metric: BadgeMetric) => void;
  label?: string;
  limit?: number;
};

type SingleProps = {
  mode: "single";
  value: BadgeMetric;
  onChange: (metric: BadgeMetric) => void;
  available?: BadgeMetric[];
  label?: string;
  footer?: ReactNode;
};

export type MetricSelectorProps = MultiProps | SingleProps;

const DEFAULT_SINGLE_AVAILABLE: BadgeMetric[] = [
  "STARS",
  "FORKS",
  "WATCHERS",
  "CONTRIBUTORS",
  "VIEWS",
  "VISITORS",
  "CLONES",
  "UNIQUE_CLONERS",
];

export function MetricSelector(props: MetricSelectorProps) {
  const label = props.label ?? (props.mode === "single" ? "Metric" : "Metrics");
  const available =
    props.mode === "single" ? (props.available ?? DEFAULT_SINGLE_AVAILABLE) : props.available;

  if (props.mode === "single") {
    const { value, onChange, footer } = props;
    return (
      <div className="space-y-2">
        <p className="text-sm font-medium text-foreground">{label}</p>
        <RepositoryStatsMetricGroup
          metrics={available}
          isSelected={(metric) => value === metric}
          onPick={onChange}
        />
        <ProfileMetricGroup
          metrics={available}
          isSelected={(metric) => value === metric}
          onPick={onChange}
        />
        <TrafficMetricGroup
          metrics={available}
          isSelected={(metric) => value === metric}
          onPick={onChange}
        />
        {footer}
      </div>
    );
  }

  const { selected, format, onToggle, limit } = props;
  const max = limit ?? (format === "COMPACT" ? 3 : 8);
  const atLimit = selected.length >= max;

  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <p className="text-sm font-medium text-foreground">{label}</p>
        <p className="text-xs text-muted-foreground">
          Selected {selected.length} of {max}
        </p>
      </div>
      <RepositoryStatsMetricGroup
        metrics={available}
        isSelected={(metric) => selected.includes(metric)}
        onPick={onToggle}
        isDisabled={(metric) => !selected.includes(metric) && atLimit}
      />
      <ProfileMetricGroup
        metrics={available}
        isSelected={(metric) => selected.includes(metric)}
        onPick={onToggle}
        isDisabled={(metric) => !selected.includes(metric) && atLimit}
      />
      <TrafficMetricGroup
        metrics={available}
        isSelected={(metric) => selected.includes(metric)}
        onPick={onToggle}
        isDisabled={(metric) => !selected.includes(metric) && atLimit}
      />
    </div>
  );
}
