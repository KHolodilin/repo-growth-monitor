import { lineStyle, metricColor } from "./seriesStyle";
import type { StatsHistoryPoint } from "./api";
import { withoutIncompletePortfolioTipDay } from "./portfolioTipDay";
import { partialDayTooltip } from "./trafficGap";
import { formatChartAxisDate, formatNumber } from "./utils";
import { repositoryLabel } from "./dashboardView";

type StatsLeader = { fullName: string; value: number };

function leadersFor(point: StatsHistoryPoint | undefined, seriesName: string) {
  if (!point) {
    return undefined;
  }
  if (seriesName === "Stars") {
    return point.starsLeaders;
  }
  if (seriesName === "Forks") {
    return point.forksLeaders;
  }
  if (seriesName === "Watchers") {
    return point.watchersLeaders;
  }
  if (seriesName === "Contributors" || seriesName === "Unique Contributors") {
    return point.contributorsLeaders;
  }
  return undefined;
}

function shareLines(
  total: number | null | undefined,
  leaders: StatsLeader[] | null | undefined,
  omitOwnerPrefix?: boolean,
) {
  if (total == null || total <= 0 || leaders == null || leaders.length === 0) {
    return "";
  }
  const rows = leaders.filter((leader) => leader.value > 0).slice(0, 3);
  if (rows.length === 0) {
    return "";
  }
  return rows
    .map(
      (leader) =>
        `<div>${repositoryLabel(leader.fullName, { omitOwnerPrefix })} - ${formatNumber(leader.value)}</div>`,
    )
    .join("");
}

type TooltipItem = {
  axisValue?: string;
  name?: string;
  seriesName: string;
  data: number | { value?: number | null } | null;
};

function pointValue(data: TooltipItem["data"]) {
  if (data == null) {
    return null;
  }
  if (typeof data === "number") {
    return data;
  }
  return data.value ?? null;
}

function tooltipItems(raw: unknown): TooltipItem[] | null {
  if (Array.isArray(raw)) {
    return raw.length === 0 ? null : raw;
  }
  if (raw && typeof raw === "object" && "seriesName" in raw) {
    return [raw as TooltipItem];
  }
  return null;
}

export function statsChartOption(
  points: StatsHistoryPoint[],
  options?: { contributorsLabel?: string; omitOwnerPrefix?: boolean },
) {
  const contributorsLabel = options?.contributorsLabel ?? "Contributors";
  const omitOwnerPrefix = options?.omitOwnerPrefix === true;
  const seriesPoints = withoutIncompletePortfolioTipDay(points);
  const byDate = new Map(seriesPoints.map((point) => [point.date, point]));
  const dates = seriesPoints.map((point) => point.date);
  return {
    collectionDates: seriesPoints
      .filter(
        (point) =>
          point.stars != null ||
          point.forks != null ||
          point.watchers != null ||
          point.contributors != null,
      )
      .map((point) => point.date),
    partialCollectionDates: seriesPoints
      .filter((point) => (point.missingRepositories ?? 0) > 0)
      .map((point) => point.date),
    animation: false,
    tooltip: {
      trigger: "item" as const,
      triggerOn: "click" as const,
      formatter: (raw: unknown) => {
        const items = tooltipItems(raw);
        if (!items) {
          return "";
        }
        const dateKey = String(items[0].axisValue ?? items[0].name ?? "");
        if (!dateKey) {
          return "";
        }
        const point = byDate.get(dateKey);
        const missing = point?.missingRepositories ?? 0;
        const partial =
          missing > 0 && point?.stars != null
            ? `<div>${partialDayTooltip(missing, dateKey, "stats")}</div>`
            : "";
        const rows = items
          .map((item) => {
            const value = pointValue(item.data);
            const shown = value === null || value === undefined ? "—" : formatNumber(value);
            const share = shareLines(value, leadersFor(point, item.seriesName), omitOwnerPrefix);
            return `<div><span style="color:${metricColor(item.seriesName)}">●</span> ${item.seriesName} - ${shown}</div>${share}`;
          })
          .join("");
        return `<div><div>${formatChartAxisDate(dateKey)}</div>${partial}${rows}</div>`;
      },
    },
    axisPointer: { show: false },
    legend: { top: 0, data: ["Stars", "Forks", "Watchers", contributorsLabel] },
    grid: {
      left: 48,
      right: 24,
      top: 48,
      bottom: 40,
      containLabel: false,
    },
    xAxis: {
      type: "category" as const,
      data: dates,
      boundaryGap: dates.length < 2,
      axisLabel: {
        hideOverlap: true,
        showMinLabel: true,
        showMaxLabel: true,
        alignMinLabel: "left" as const,
        alignMaxLabel: "right" as const,
        formatter: (value: string) => formatChartAxisDate(String(value)),
      },
    },
    yAxis: { type: "value" as const },
    series: [
      {
        name: "Stars",
        ...lineStyle("Stars"),
        type: "line" as const,
        showSymbol: true,
        symbolSize: 8,
        connectNulls: true,
        data: seriesPoints.map((point) => point.stars),
      },
      {
        name: "Forks",
        ...lineStyle("Forks"),
        type: "line" as const,
        showSymbol: true,
        symbolSize: 8,
        connectNulls: true,
        data: seriesPoints.map((point) => point.forks),
      },
      {
        name: "Watchers",
        ...lineStyle("Watchers"),
        type: "line" as const,
        showSymbol: true,
        symbolSize: 8,
        connectNulls: true,
        data: seriesPoints.map((point) => point.watchers),
      },
      {
        name: contributorsLabel,
        ...lineStyle(contributorsLabel),
        type: "line" as const,
        showSymbol: true,
        symbolSize: 8,
        connectNulls: true,
        data: seriesPoints.map((point) => point.contributors),
      },
    ],
  };
}
