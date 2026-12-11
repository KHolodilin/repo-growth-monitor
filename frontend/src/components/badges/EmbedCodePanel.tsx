import { useState } from "react";
import { Copy } from "lucide-react";
import { copyText } from "../../lib/badges/api";
import { Button } from "../ui";

export function EmbedCodePanel({
  markdown,
  loading = false,
  emptyMessage = "Save your badge to generate Markdown.",
  caption = "One SVG image. The ranking updates automatically.",
}: {
  markdown: string | null;
  loading?: boolean;
  emptyMessage?: string;
  caption?: string;
}) {
  const [copied, setCopied] = useState(false);
  const [copyError, setCopyError] = useState<string | null>(null);

  async function onCopy() {
    if (!markdown) {
      return;
    }
    setCopyError(null);
    const ok = await copyText(markdown);
    if (!ok) {
      setCopyError("Could not copy to clipboard. Select the code and copy manually.");
      return;
    }
    setCopied(true);
    window.setTimeout(() => setCopied(false), 2000);
  }

  return (
    <section
      className="space-y-3 rounded-xl border bg-card p-5 shadow-xs"
      aria-label="README Markdown"
    >
      <div className="flex items-center justify-between gap-2">
        <h2 className="text-sm font-medium text-foreground">README Markdown</h2>
        <Button
          type="button"
          className="gap-1.5 border border-border bg-card text-foreground hover:bg-muted"
          disabled={!markdown || loading}
          onClick={() => void onCopy()}
          aria-label="Copy README markdown"
        >
          <Copy className="h-3.5 w-3.5" aria-hidden="true" />
          {copied ? "Copied" : "Copy"}
        </Button>
      </div>
      {loading && (
        <p role="status" className="text-sm text-muted-foreground">
          Loading embed code…
        </p>
      )}
      {!loading && !markdown && (
        <p className="rounded-md border bg-muted/40 px-3 py-4 text-sm text-muted-foreground">
          {emptyMessage}
        </p>
      )}
      {markdown && (
        <pre className="max-h-64 overflow-auto rounded-md border bg-muted/40 p-3 font-mono text-xs whitespace-pre-wrap break-all">
          {markdown}
        </pre>
      )}
      <p className="text-xs text-muted-foreground">{caption}</p>
      {copyError && (
        <p role="alert" className="text-sm text-red-700">
          {copyError}
        </p>
      )}
    </section>
  );
}
