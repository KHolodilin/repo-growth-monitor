import { useEffect, useState } from "react";
import { getBadgeClicks, getBadgeKitClicks } from "../../lib/badges/api";
import type { BadgePeriod, ClickStatsResponse, SavedBadgeRef } from "../../lib/badges/types";
import { ApiError } from "../../lib/api";
import { formatNumber } from "../../lib/utils";
import { PeriodSelector } from "./PeriodSelector";
import { Button } from "../ui";

export function BadgeClickStatistics({
  target,
  onClose,
}: {
  target: SavedBadgeRef;
  onClose: () => void;
}) {
  const [period, setPeriod] = useState<BadgePeriod>("30d");
  const loadKey = `${target.kind}:${target.id}:${period}`;
  const [seenKey, setSeenKey] = useState(loadKey);
  const [stats, setStats] = useState<ClickStatsResponse | null>(null);
  const [status, setStatus] = useState<"loading" | "ready" | "error" | "forbidden" | "empty">(
    "loading",
  );
  const [message, setMessage] = useState<string | null>(null);

  if (loadKey !== seenKey) {
    setSeenKey(loadKey);
    setStatus("loading");
    setMessage(null);
  }

  useEffect(() => {
    let cancelled = false;
    const load =
      target.kind === "badge"
        ? getBadgeClicks(target.id, period)
        : getBadgeKitClicks(target.id, period);
    void load
      .then((response) => {
        if (cancelled) {
          return;
        }
        const points = Array.isArray(response.points) ? response.points : [];
        const normalized = { ...response, points };
        setStats(normalized);
        if (points.length === 0 && normalized.totalClicks === 0 && normalized.totalLoads === 0) {
          setStatus("empty");
        } else {
          setStatus("ready");
        }
      })
      .catch((err: unknown) => {
        if (cancelled) {
          return;
        }
        if (err instanceof ApiError && err.status === 403) {
          setStatus("forbidden");
          setMessage(err.message);
          return;
        }
        setStatus("error");
        setMessage(err instanceof Error ? err.message : "Failed to load click statistics");
      });
    return () => {
      cancelled = true;
    };
  }, [target, period]);

  return (
    <section
      className="space-y-4 rounded-xl border bg-card p-4 shadow-xs"
      aria-label={`Click statistics for ${target.label}`}
    >
      <div className="flex items-start justify-between gap-3">
        <div>
          <h2 className="text-sm font-medium text-foreground">Click statistics</h2>
          <p className="text-xs text-muted-foreground">{target.label}</p>
        </div>
        <Button
          type="button"
          className="bg-muted text-foreground hover:bg-muted/80"
          onClick={onClose}
        >
          Close
        </Button>
      </div>

      <PeriodSelector period={period} onPeriod={setPeriod} />

      {status === "loading" && (
        <p role="status" className="text-sm text-muted-foreground">
          Loading statistics…
        </p>
      )}
      {status === "forbidden" && (
        <p role="alert" className="text-sm text-amber-900">
          {message ?? "Admin access required."}
        </p>
      )}
      {status === "error" && (
        <p role="alert" className="text-sm text-red-700">
          {message}
        </p>
      )}
      {status === "empty" && (
        <p className="text-sm text-muted-foreground">No clicks or loads recorded yet.</p>
      )}
      {(status === "ready" || status === "empty") && stats && (
        <div className="grid gap-3 sm:grid-cols-2">
          <div className="rounded-md border px-3 py-2">
            <p className="text-xs text-muted-foreground">Clicks</p>
            <p className="text-lg font-medium">{formatNumber(stats.totalClicks)}</p>
          </div>
          <div className="rounded-md border px-3 py-2">
            <p className="text-xs text-muted-foreground">Loads</p>
            <p className="text-lg font-medium">{formatNumber(stats.totalLoads)}</p>
          </div>
        </div>
      )}
      {status === "ready" && stats?.blocks && stats.blocks.length > 0 && (
        <ul className="space-y-1 text-sm">
          {stats.blocks.map((block) => (
            <li key={block.badgeId} className="flex justify-between gap-2 border-b py-1">
              <span>{block.type}</span>
              <span className="text-muted-foreground">
                {formatNumber(block.clicks)} clicks · {formatNumber(block.loads)} loads
              </span>
            </li>
          ))}
        </ul>
      )}
      {status === "ready" && stats && stats.points.length > 0 && (
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead>
              <tr className="border-b text-muted-foreground">
                <th className="py-1 font-medium">Date</th>
                <th className="py-1 font-medium">Clicks</th>
                <th className="py-1 font-medium">Loads</th>
              </tr>
            </thead>
            <tbody>
              {stats.points.map((point) => (
                <tr key={point.date} className="border-b border-dashed">
                  <td className="py-1">{point.date}</td>
                  <td className="py-1">{formatNumber(point.clicks)}</td>
                  <td className="py-1">{formatNumber(point.loads)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
