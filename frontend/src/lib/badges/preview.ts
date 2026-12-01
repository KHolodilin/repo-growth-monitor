import { ApiError } from "../api";
import { previewBadge } from "./api";
import { kitChildConfigs } from "./config";
import type { BadgeConfig, PreviewStatus, ProfileKitConfig } from "./types";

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

function joinKitPreview(parts: { markup: string; contentType: string }[]): {
  markup: string;
  contentType: string;
} {
  if (parts.length === 0) {
    return { markup: "", contentType: "image/svg+xml" };
  }
  const hasHtml = parts.some((part) => part.contentType.includes("text/html"));
  if (!hasHtml) {
    return {
      markup: parts.map((part) => part.markup).join("\n"),
      contentType: "image/svg+xml",
    };
  }
  // Mixed kit (SVG blocks + Top repos HTML): wrap each child for iframe preview.
  const body = parts
    .map((part) => {
      if (part.contentType.includes("text/html")) {
        return part.markup;
      }
      return `<div class="rgm-kit-svg">${part.markup}</div>`;
    })
    .join("\n");
  return {
    markup: `<!DOCTYPE html><html><head><meta charset="utf-8"><style>.rgm-kit-svg{margin-bottom:16px}.rgm-kit-svg svg{max-width:100%;height:auto;display:block}</style></head><body>${body}</body></html>`,
    contentType: "text/html",
  };
}

/** Compose kit preview by calling the same badge-preview API used for each child type. */
async function loadKitPreview(
  ownerId: string | number,
  kit: ProfileKitConfig,
  signal?: AbortSignal,
): Promise<{ markup: string; contentType: string }> {
  const children = kitChildConfigs(kit);
  if (children.length === 0) {
    return { markup: "", contentType: "image/svg+xml" };
  }
  const parts: { markup: string; contentType: string }[] = [];
  for (const child of children) {
    const part = await previewBadge(ownerId, child, signal);
    if (signal?.aborted) {
      return { markup: "", contentType: "image/svg+xml" };
    }
    if (part.markup.trim()) {
      parts.push(part);
    }
  }
  return joinKitPreview(parts);
}

/**
 * Loads a preview and ignores stale responses via AbortSignal + generation token.
 * Callers bump `generation` on each new request; only the matching generation applies.
 * Profile kits compose child badge previews in README order (no separate kit SVG API).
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
    const result =
      config.type === "PROFILE_KIT"
        ? await loadKitPreview(ownerId, config, signal)
        : await previewBadge(ownerId, config, signal);
    if (signal?.aborted) {
      return;
    }
    if (!result.markup.trim()) {
      apply(generation, {
        status: "empty",
        svg: null,
        contentType: null,
        message:
          config.type === "PROFILE_KIT"
            ? "Enable at least one kit block to preview."
            : "No preview available for this configuration.",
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
