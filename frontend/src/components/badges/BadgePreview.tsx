import type { PreviewStatus } from "../../lib/badges/types";
import { Skeleton } from "../ui";

function isHtmlMarkup(markup: string, contentType: string | null): boolean {
  if (contentType?.includes("text/html")) {
    return true;
  }
  const trimmed = markup.trimStart();
  return (
    trimmed.startsWith("<!DOCTYPE") ||
    trimmed.startsWith("<html") ||
    trimmed.includes("data-rgm-top-repos") ||
    (trimmed.startsWith("<style") && trimmed.includes("rgm-top"))
  );
}

/**
 * srcDoc inherits the parent document base URL (/admin/...), so relative resolution can
 * hit secured admin routes and surface "Authentication required" inside the preview.
 * An explicit about:blank base keeps the widget self-contained. Public widget.html is unchanged.
 */
export function wrapHtmlPreviewDocument(markup: string): string {
  const trimmed = markup.trimStart();
  if (/^<!DOCTYPE/i.test(trimmed) || /^<html[\s>]/i.test(trimmed)) {
    if (/<base\s/i.test(trimmed)) {
      return markup;
    }
    if (/<head[^>]*>/i.test(trimmed)) {
      return trimmed.replace(/<head([^>]*)>/i, '<head$1><base href="about:blank">');
    }
    return trimmed.replace(
      /<html([^>]*)>/i,
      '<html$1><head><meta charset="utf-8"><base href="about:blank"></head>',
    );
  }
  return (
    '<!DOCTYPE html><html><head><meta charset="utf-8"><base href="about:blank"></head><body>' +
    markup +
    "</body></html>"
  );
}

export function BadgePreview({
  status,
  svg,
  contentType = null,
  message,
  onRetry,
}: {
  status: PreviewStatus;
  svg: string | null;
  contentType?: string | null;
  message: string | null;
  onRetry?: () => void;
}) {
  const html = Boolean(svg && isHtmlMarkup(svg, contentType));
  const showHtmlFrame = Boolean(
    svg && (status === "ready" || status === "partial" || status === "loading") && html,
  );

  return (
    <section
      className="space-y-3 rounded-xl border bg-card p-5 shadow-xs"
      aria-label="Live preview"
    >
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="text-sm font-medium text-foreground">Live preview</h2>
        <p className="text-xs text-muted-foreground">Actual size · 360 px</p>
      </div>
      {status === "loading" && !svg && <Skeleton className="h-28 w-full" />}
      {status === "forbidden" && (
        <p
          role="alert"
          className="rounded-md border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-950"
        >
          {message ?? "Admin access required to preview badges."}
        </p>
      )}
      {status === "error" && (
        <div className="space-y-2">
          <p
            role="alert"
            className="rounded-md border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-900"
          >
            {message ?? "Preview unavailable"}
          </p>
          {onRetry && (
            <button
              type="button"
              className="text-sm font-medium text-primary hover:underline"
              onClick={onRetry}
            >
              Retry
            </button>
          )}
        </div>
      )}
      {status === "empty" && (
        <p className="rounded-md border border-dashed px-3 py-6 text-center text-sm text-muted-foreground">
          {message ?? "Configure a badge to see a preview."}
        </p>
      )}
      {status === "partial" && message && (
        <p
          role="status"
          className="rounded-md border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-950"
        >
          {message}
        </p>
      )}
      {showHtmlFrame && svg && (
        <div className="max-w-full overflow-x-auto rounded-md border bg-muted/30 p-4">
          <iframe
            title="Badge preview"
            className="block border-0 bg-transparent"
            style={{ minHeight: 280, height: 420, width: "100%", maxWidth: 360 }}
            sandbox="allow-popups allow-popups-to-escape-sandbox"
            srcDoc={wrapHtmlPreviewDocument(svg)}
          />
        </div>
      )}
      {svg && (status === "ready" || status === "partial" || status === "loading") && !html && (
        <div
          className="flex max-w-[360px] flex-col gap-4 overflow-hidden rounded-md border bg-muted/30 p-4 [&_svg]:block [&_svg]:h-auto [&_svg]:max-w-full"
          // SVG comes from the admin preview pipeline (trusted same-origin response).
          dangerouslySetInnerHTML={{ __html: svg }}
        />
      )}
      {status === "loading" && svg && (
        <p role="status" className="text-xs text-muted-foreground">
          Updating preview…
        </p>
      )}
    </section>
  );
}
