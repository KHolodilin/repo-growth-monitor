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

export function BadgePreview({
  status,
  svg,
  contentType = null,
  message,
}: {
  status: PreviewStatus;
  svg: string | null;
  contentType?: string | null;
  message: string | null;
}) {
  const html = Boolean(svg && isHtmlMarkup(svg, contentType));

  return (
    <section className="space-y-3" aria-label="Badge preview">
      <h2 className="text-sm font-medium text-foreground">Preview</h2>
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
        <p
          role="alert"
          className="rounded-md border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-900"
        >
          {message ?? "Preview failed."}
        </p>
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
      {svg && (status === "ready" || status === "partial" || status === "loading") && html && (
        <div className="max-w-full overflow-x-auto rounded-md border bg-card p-4">
          <iframe
            title="Top repositories widget preview"
            className="block border-0 bg-transparent"
            style={{ minHeight: 280, height: 420, width: "100%", minWidth: 680 }}
            sandbox="allow-popups allow-popups-to-escape-sandbox"
            srcDoc={svg}
          />
        </div>
      )}
      {svg && (status === "ready" || status === "partial" || status === "loading") && !html && (
        <div
          className="flex max-w-full flex-col gap-4 overflow-hidden rounded-md border bg-card p-4 [&_svg]:block [&_svg]:h-auto [&_svg]:max-w-full"
          // SVG comes from the admin preview pipeline (trusted same-origin response).
          // Constrained for constructor preview; embed/README export keeps intrinsic width.
          // Profile kit may inject multiple child SVGs in README order.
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
