import { lineStyle, metricColor } from "./seriesStyle";
import { withoutIncompletePortfolioTipDay } from "./portfolioTipDay";
import { partialDayTooltip } from "./trafficGap";
import { formatChartAxisDate, formatNumber } from "./utils";
import { repositoryLabel } from "./dashboardView";

type TrafficLeader = { fullName: string; value: number };

type DashboardTrafficPoint = {
  date: string;
  views: number | null;
  visitors: number | null;
  clones: number | null;
  uniqueCloners?: number | null;
  viewsLeaders?: TrafficLeader[] | null;
  visitorsLeaders?: TrafficLeader[] | null;
  clonesLeaders?: TrafficLeader[] | null;
  missingRepositories?: number;
};

function leadersFor(point: DashboardTrafficPoint | undefined, seriesName: string) {
  if (!point) {
    return undefined;
  }
  if (seriesName === "Views") {
    return point.viewsLeaders;
  }
  if (seriesName === "Visitors") {
    return point.visitorsLeaders;
  }
  if (seriesName === "Clones") {
    return point.clonesLeaders;
  }
  return undefined;
}

function shareLines(
  total: number | null | undefined,
  leaders: TrafficLeader[] | null | undefined,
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

export function dashboardTrafficOption(
  traffic: DashboardTrafficPoint[],
  options?: { omitOwnerPrefix?: boolean },
) {
  const omitOwnerPrefix = options?.omitOwnerPrefix === true;
  const points = withoutIncompletePortfolioTipDay(traffic);
  const byDate = new Map(points.map((point) => [point.date, point]));
  return {
    collectionDates: points
      .filter((point) => point.views != null || point.visitors != null || point.clones != null)
      .map((point) => point.date),
    partialCollectionDates: points
      .filter((point) => (point.missingRepositories ?? 0) > 0)
      .map((point) => point.date),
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
          missing > 0 && point?.views != null
            ? `<div>${partialDayTooltip(missing, dateKey)}</div>`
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
    legend: { top: 0, data: ["Views", "Visitors", "Clones", "Unique Cloners"] },
    grid: { left: 48, right: 72, top: 40, bottom: 40, containLabel: false },
    xAxis: {
      type: "category" as const,
      data: points.map((point) => point.date),
      boundaryGap: points.length < 2,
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
      ...metricSeries(points, "views", "Views", metricColor("Views")!),
      ...metricSeries(points, "visitors", "Visitors", metricColor("Visitors")!),
      ...metricSeries(points, "clones", "Clones", metricColor("Clones")!),
      ...metricSeries(points, "uniqueCloners", "Unique Cloners", metricColor("Unique Cloners")!),
    ],
  };
}

type TrafficMetricKey = "views" | "visitors" | "clones" | "uniqueCloners";

function metricSeries(
  traffic: DashboardTrafficPoint[],
  metric: TrafficMetricKey,
  name: string,
  color: string,
) {
  return [
    {
      name,
      type: "line" as const,
      ...lineStyle(name),
      color,
      showSymbol: true,
      symbolSize: 8,
      connectNulls: true,
      data: traffic.map((point) => point[metric] ?? null),
    },
  ];
}
