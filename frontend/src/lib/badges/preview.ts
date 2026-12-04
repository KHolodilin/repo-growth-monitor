import { ApiError } from "../api";
import { previewBadge } from "./api";
import type { BadgeConfig, PreviewStatus } from "./types";

export type PreviewState = {
  status: PreviewStatus;
  svg: string | null;
  contentType: string | null;
  message: string | null;
};

export function idlePreview(): PreviewState {
  return { status: "empty", svg: null, contentType: null, message: null };
}

export function loadingPreview(previous: PreviewState | null = null): PreviewState {
  return {
    status: "loading",
    svg: previous?.svg ?? null,
    contentType: previous?.contentType ?? null,
    message: null,
  };
}

function isPartialMarkup(markup: string): boolean {
  return markup.includes('data-status="partial"') || markup.includes("data-partial=");
}

/**
 * Loads a preview and ignores stale responses via AbortSignal + generation token.
 * Callers bump `generation` on each new request; only the matching generation applies.
 * Top repositories Live preview uses the Appendix A6 SVG (public widget.html stays HTML).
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
    const result = await previewBadge(ownerId, config, signal);
    if (signal?.aborted) {
      return;
    }
    if (!result.markup.trim()) {
      apply(generation, {
        status: "empty",
        svg: null,
        contentType: null,
        message: "No preview available for this configuration.",
      });
      return;
    }
    const partial = isPartialMarkup(result.markup);
    apply(generation, {
      status: partial ? "partial" : "ready",
      svg: result.markup,
      contentType: result.contentType,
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
        contentType: null,
        message: err.message || "Admin role required",
      });
      return;
    }
    if (err instanceof ApiError && err.status === 401) {
      apply(generation, {
        status: "forbidden",
        svg: null,
        contentType: null,
        message: err.message || "Sign in required to preview badges.",
      });
      return;
    }
    apply(generation, {
      status: "error",
      svg: null,
      contentType: null,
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
