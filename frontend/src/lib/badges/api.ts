import { api } from "../api";
import type {
  BadgeConfig,
  BadgePeriod,
  BadgeRecord,
  ClickStatPoint,
  ClickStatsResponse,
  EmbedCodeResponse,
} from "./types";
import { toBadgeUpsertBody } from "./upsert";

/** Backend ClickStats wire shape (daily/period*) → UI ClickStatsResponse. */
type ClickStatsWire = {
  period?: string;
  periodClicks?: number;
  periodLoads?: number;
  totalClicks?: number;
  totalLoads?: number;
  daily?: ClickStatPoint[];
  points?: ClickStatPoint[];
};

export function toClickStatsResponse(body: ClickStatsWire | null | undefined): ClickStatsResponse {
  const points = Array.isArray(body?.points)
    ? body.points
    : Array.isArray(body?.daily)
      ? body.daily
      : [];
  return {
    period: (body?.period as BadgePeriod) ?? "30d",
    totalClicks: body?.periodClicks ?? body?.totalClicks ?? 0,
    totalLoads: body?.periodLoads ?? body?.totalLoads ?? 0,
    points,
  };
}

export type BadgeListResponse = {
  items: BadgeRecord[];
  nextCursor: string | null;
};

export type CreateBadgeRequest = {
  config: BadgeConfig;
};

export type PublicationUpdate = {
  published: boolean;
};

export type BadgePreviewResponse = {
  svg: string;
  contentType?: string;
  publicProjection?: boolean;
};

export type BadgePreviewMarkup = {
  markup: string;
  contentType: string;
};

export async function listOwnerBadges(ownerId: string | number): Promise<BadgeListResponse> {
  const body = await api<BadgeListResponse | BadgeRecord[]>(
    `/api/v1/admin/owners/${encodeURIComponent(ownerId)}/badges`,
  );
  if (Array.isArray(body)) {
    return { items: body, nextCursor: null };
  }
  return {
    items: Array.isArray(body.items) ? body.items : [],
    nextCursor: body.nextCursor ?? null,
  };
}

export async function createBadge(
  ownerId: string | number,
  body: CreateBadgeRequest,
  idempotencyKey?: string,
): Promise<BadgeRecord> {
  const headers: HeadersInit = {};
  if (idempotencyKey) {
    headers["Idempotency-Key"] = idempotencyKey;
  }
  return api<BadgeRecord>(`/api/v1/admin/owners/${encodeURIComponent(ownerId)}/badges`, {
    method: "POST",
    headers,
    body: JSON.stringify(toBadgeUpsertBody(body.config)),
  });
}

export async function getBadge(badgeId: number): Promise<BadgeRecord> {
  return api<BadgeRecord>(`/api/v1/admin/badges/${badgeId}`);
}

export async function updateBadge(
  badgeId: number,
  body: CreateBadgeRequest & { version: number },
): Promise<BadgeRecord> {
  return api<BadgeRecord>(`/api/v1/admin/badges/${badgeId}`, {
    method: "PUT",
    body: JSON.stringify(toBadgeUpsertBody(body.config, { version: body.version })),
  });
}

export async function previewBadge(
  ownerId: string | number,
  config: BadgeConfig,
  signal?: AbortSignal,
): Promise<BadgePreviewMarkup> {
  const response = await api<BadgePreviewResponse>(
    `/api/v1/admin/owners/${encodeURIComponent(ownerId)}/badge-previews`,
    {
      method: "POST",
      body: JSON.stringify(toBadgeUpsertBody(config)),
      signal,
    },
  );
  return {
    markup: response?.svg ?? "",
    contentType: response?.contentType ?? "image/svg+xml",
  };
}

export async function getBadgeEmbedCode(badgeId: number): Promise<EmbedCodeResponse> {
  return api<EmbedCodeResponse>(`/api/v1/admin/badges/${badgeId}/embed-code`);
}

export async function getBadgeClicks(
  badgeId: number,
  period: BadgePeriod = "30d",
): Promise<ClickStatsResponse> {
  const body = await api<ClickStatsWire>(
    `/api/v1/admin/badges/${badgeId}/clicks?period=${encodeURIComponent(period)}`,
  );
  return toClickStatsResponse(body);
}

export async function updateBadgePublication(
  badgeId: number,
  body: PublicationUpdate,
): Promise<BadgeRecord> {
  return api<BadgeRecord>(`/api/v1/admin/badges/${badgeId}/publication`, {
    method: "PUT",
    body: JSON.stringify(body),
  });
}

export async function deleteBadge(badgeId: number): Promise<void> {
  await api<void>(`/api/v1/admin/badges/${badgeId}`, { method: "DELETE" });
}

export async function copyText(text: string): Promise<boolean> {
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text);
      return true;
    }
  } catch {
    // Fall through to execCommand fallback.
  }
  try {
    const area = document.createElement("textarea");
    area.value = text;
    area.setAttribute("readonly", "");
    area.style.position = "fixed";
    area.style.left = "-9999px";
    document.body.appendChild(area);
    area.select();
    const ok = document.execCommand("copy");
    document.body.removeChild(area);
    return ok;
  } catch {
    return false;
  }
}
