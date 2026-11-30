import type { PreviewStatus } from "../../lib/badges/types";
import { Skeleton } from "../ui";

export function BadgePreview({
  status,
  svg,
  message,
}: {
  status: PreviewStatus;
  svg: string | null;
  message: string | null;
}) {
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
      {svg && (status === "ready" || status === "partial" || status === "loading") && (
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
