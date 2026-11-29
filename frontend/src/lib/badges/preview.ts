import { ApiError } from "../api";
import { previewBadge } from "./api";
import type { BadgeConfig, PreviewStatus } from "./types";

export type PreviewState = {
  status: PreviewStatus;
  svg: string | null;
  message: string | null;
};

export function idlePreview(): PreviewState {
  return { status: "empty", svg: null, message: null };
}

export function loadingPreview(previous: PreviewState | null = null): PreviewState {
  return {
    status: "loading",
    svg: previous?.svg ?? null,
    message: null,
  };
}

/**
 * Loads a preview and ignores stale responses via AbortSignal + generation token.
 * Callers bump `generation` on each new request; only the matching generation applies.
 */
export async function loadPreview(
  ownerId: string | number,
  config: BadgeConfig,
  generation: number,
  apply: (generation: number, state: PreviewState) => void,
  signal?: AbortSignal,
): Promise<void> {
  apply(generation, loadingPreview());
  try {
    const svg = await previewBadge(ownerId, config, signal);
    if (signal?.aborted) {
      return;
    }
    if (!svg.trim()) {
      apply(generation, {
        status: "empty",
        svg: null,
        message: "No preview available for this configuration.",
      });
      return;
    }
    const partial = svg.includes('data-status="partial"') || svg.includes("data-partial=");
    apply(generation, {
      status: partial ? "partial" : "ready",
      svg,
      message: partial ? "Some metrics are incomplete for the selected period." : null,
    });
  } catch (err) {
    if (signal?.aborted || (err instanceof DOMException && err.name === "AbortError")) {
      return;
    }
    if (err instanceof ApiError && err.status === 403) {
      apply(generation, {
        status: "forbidden",
        svg: null,
        message: err.message || "Admin role required",
      });
      return;
    }
    if (err instanceof ApiError && err.status === 401) {
      apply(generation, {
        status: "forbidden",
        svg: null,
        message: err.message || "Sign in required to preview badges.",
      });
      return;
    }
    apply(generation, {
      status: "error",
      svg: null,
      message: err instanceof Error ? err.message : "Preview failed",
    });
  }
}

export function applyIfCurrent(
  current: number,
  generation: number,
  state: PreviewState,
  setState: (state: PreviewState) => void,
): void {
  if (current === generation) {
    setState(state);
  }
}
