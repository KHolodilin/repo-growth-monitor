import { useEffect, useRef, useState, type ReactNode } from "react";
import { SlidersHorizontal } from "lucide-react";
import { Button } from "./ui";
import { api, type Repository } from "../lib/api";
import { REPOSITORY_TRACKING_CHANGED } from "../lib/collectProgress";
import {
  getRepositoryPublication,
  previewRepositoryPublication,
  samePublicationPolicy,
  saveRepositoryPublication,
  type PublicationAdminView,
  type PublicationImpact,
  type PublicationPolicy,
} from "../lib/publicationApi";

const MODULES: { key: Exclude<keyof PublicationPolicy, "dashboard">; label: string }[] = [
  { key: "traffic", label: "Traffic" },
  { key: "stats", label: "Stats" },
  { key: "search", label: "Search Visibility" },
  { key: "topics", label: "Topics Visibility" },
  { key: "growthEvents", label: "Growth Events" },
];

export function RepositoryPublicationEditor({
  repository,
  open,
  onToggle,
  onTrackingSaved,
  activity,
}: {
  repository: Repository;
  open: boolean;
  onToggle: () => void;
  onTrackingSaved?: (repository: Repository) => void;
  activity: ReactNode;
}) {
  const [saved, setSaved] = useState<PublicationAdminView | null>(null);
  const [draft, setDraft] = useState<PublicationPolicy | null>(null);
  const [trackingDraft, setTrackingDraft] = useState(repository.trackingEnabled);
  const [trackingSource, setTrackingSource] = useState(repository.trackingEnabled);
  const [loading, setLoading] = useState(true);
  const [impact, setImpact] = useState<PublicationImpact | null>(null);
  const [impactLoading, setImpactLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const impactVersion = useRef(0);

  if (repository.trackingEnabled !== trackingSource) {
    setTrackingSource(repository.trackingEnabled);
    setTrackingDraft(repository.trackingEnabled);
  }

  useEffect(() => {
    let active = true;
    getRepositoryPublication(repository.id)
      .then((publication) => {
        if (!active || !isPublicationView(publication)) return;
        setSaved(publication);
        setDraft((current) => current ?? publication.configured);
        setError(null);
      })
      .catch((err: unknown) => {
        if (active) setError(errorMessage(err));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
      impactVersion.current += 1;
    };
  }, [repository.id]);

  const publicationDirty = !samePublicationPolicy(saved?.configured, draft);
  const trackingDirty = trackingDraft !== repository.trackingEnabled;
  const dirty = publicationDirty || trackingDirty;
  const trackingBlocked = repository.accessible === false && !repository.trackingEnabled;

  async function preview(next: PublicationPolicy) {
    if (!saved || samePublicationPolicy(saved.configured, next)) {
      impactVersion.current += 1;
      setImpact(null);
      setImpactLoading(false);
      setError(null);
      return;
    }
    const version = ++impactVersion.current;
    setImpact(null);
    setImpactLoading(true);
    setError(null);
    try {
      const nextImpact = await previewRepositoryPublication(repository.id, next, saved.revision);
      if (version === impactVersion.current) setImpact(nextImpact);
    } catch (err) {
      if (version === impactVersion.current) setError(errorMessage(err));
    } finally {
      if (version === impactVersion.current) setImpactLoading(false);
    }
  }

  function change(key: keyof PublicationPolicy, checked: boolean) {
    if (!draft || saving) return;
    const next = { ...draft, [key]: checked };
    setDraft(next);
    void preview(next);
  }

  function changeTracking(checked: boolean) {
    if (saving || trackingBlocked) return;
    setTrackingDraft(checked);
    setError(null);
  }

  function cancel() {
    if (!saved || saving) return;
    impactVersion.current += 1;
    setDraft(saved.configured);
    setTrackingDraft(repository.trackingEnabled);
    setImpact(null);
    setImpactLoading(false);
    setError(null);
  }

  async function save() {
    if (!saved || !draft || !dirty || saving || impactLoading) return;
    if (publicationDirty && !impact) return;
    if (
      trackingDirty &&
      !trackingDraft &&
      !window.confirm("Stop tracking this repository? Collection stops. Stored data stays.")
    ) {
      return;
    }
    setSaving(true);
    setError(null);
    try {
      if (publicationDirty && impact) {
        const result = await saveRepositoryPublication(
          repository.id,
          draft,
          saved.revision,
          impact,
        );
        setSaved(result.publication);
        setDraft(result.publication.configured);
        setImpact(null);
      }
      if (trackingDirty) {
        const updated = await api<Repository>(
          `/api/v1/admin/repositories/${repository.id}/tracking`,
          {
            method: "POST",
            body: JSON.stringify({ enabled: trackingDraft }),
          },
        );
        setTrackingDraft(updated.trackingEnabled);
        onTrackingSaved?.(updated);
        window.dispatchEvent(new Event(REPOSITORY_TRACKING_CHANGED));
      }
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setSaving(false);
    }
  }

  const badgeCount = impact?.affectedBadges.length ?? 0;
  const buttonLabel =
    badgeCount > 0
      ? `Save & unpublish ${badgeCount} ${badgeCount === 1 ? "badge" : "badges"}`
      : saving
        ? "Saving…"
        : "Save";
  const saveDisabled = !dirty || impactLoading || saving || (publicationDirty && !impact);
  const statusLabel = publicationStatus(saved, draft, open, loading);
  const statusClassName =
    statusLabel === "Published"
      ? "text-sm font-bold text-emerald-700"
      : "text-sm text-muted-foreground";

  return (
    <>
      <div className="flex w-full min-w-0 max-w-full flex-col gap-3 sm:w-auto sm:items-end">
        <div className="flex min-w-0 max-w-full flex-wrap items-center justify-between gap-3 sm:justify-end">
          <span className={statusClassName} aria-live="polite">
            {statusLabel}
          </span>
          <Button
            className="inline-flex min-h-11 shrink-0 items-center gap-2 bg-card text-foreground hover:bg-muted"
            aria-expanded={open}
            aria-controls={`publication-editor-${repository.id}`}
            onClick={onToggle}
          >
            <SlidersHorizontal className="size-4 shrink-0" aria-hidden="true" />
            Edit
          </Button>
        </div>
        {activity}
      </div>
      {open && (
        <section
          id={`publication-editor-${repository.id}`}
          aria-label={`${repository.name} publication settings`}
          className="col-span-full w-full min-w-0 max-w-full space-y-4 rounded-lg border bg-muted/30 p-4"
        >
          <div className="min-w-0 max-w-full">
            <h2 className="min-w-0 max-w-full break-words font-medium [overflow-wrap:anywhere]">
              {repository.name}
            </h2>
            <p className="mt-1 break-all text-sm text-muted-foreground">
              Public path: {saved?.canonicalPath ?? "Loading…"}
            </p>
          </div>

          {loading && <p role="status">Loading publication settings…</p>}
          {!loading && !saved && error && (
            <p role="alert" className="break-words text-sm text-red-700">
              {error}
            </p>
          )}
          {!loading && saved && draft && (
            <>
              <label
                className={`flex min-h-11 items-center gap-3 rounded-md border bg-card px-3 py-2 ${
                  trackingBlocked || saving ? "cursor-not-allowed opacity-60" : "cursor-pointer"
                }`}
              >
                <input
                  type="checkbox"
                  checked={trackingDraft}
                  disabled={trackingBlocked || saving}
                  onChange={(event) => changeTracking(event.target.checked)}
                />
                <span className="font-medium">Track repository</span>
              </label>

              <label className="flex min-h-11 cursor-pointer items-center gap-3 rounded-md border bg-card px-3 py-2">
                <input
                  type="checkbox"
                  checked={draft.dashboard}
                  disabled={saving}
                  onChange={(event) => change("dashboard", event.target.checked)}
                />
                <span className="font-medium">Publish repository page</span>
              </label>

              <fieldset className="grid min-w-0 grid-cols-1 gap-2 sm:grid-cols-2">
                <legend className="mb-2 text-sm font-medium">Published tabs</legend>
                {MODULES.map(({ key, label }) => (
                  <label
                    key={key}
                    className="flex min-h-11 cursor-pointer items-center gap-3 rounded-md border bg-card px-3 py-2 has-disabled:cursor-not-allowed has-disabled:opacity-60"
                  >
                    <input
                      type="checkbox"
                      checked={draft[key]}
                      disabled={!draft.dashboard || saving}
                      onChange={(event) => change(key, event.target.checked)}
                    />
                    <span>{label}</span>
                  </label>
                ))}
              </fieldset>

              <div className="rounded-md border bg-card px-3 py-2 text-sm">
                <p>
                  Visibility: <span className="font-medium">{visibilityLabel(saved)}</span>
                </p>
                {saved.visibilityVerifiedAt && (
                  <p className="mt-1 text-muted-foreground">
                    Verified {formatDate(saved.visibilityVerifiedAt)}
                  </p>
                )}
                {saved.blockReasons.length > 0 && (
                  <ul className="mt-2 list-disc space-y-1 pl-5 text-amber-800">
                    {saved.blockReasons.map((reason) => (
                      <li key={reason}>{blockReasonLabel(reason)}</li>
                    ))}
                  </ul>
                )}
              </div>

              {impactLoading && <p role="status">Checking published badge dependencies…</p>}
              {badgeCount > 0 && (
                <div role="alert" className="rounded-md border border-amber-300 bg-amber-50 p-3">
                  <p className="font-medium text-amber-950">
                    Saving will unpublish {badgeCount} {badgeCount === 1 ? "badge" : "badges"}:
                  </p>
                  <ul className="mt-2 space-y-2 text-sm text-amber-950">
                    {impact?.affectedBadges.map((badge) => (
                      <li key={badge.id} className="break-words [overflow-wrap:anywhere]">
                        <span className="font-medium">{badge.name}</span> ({badgeType(badge.type)})
                        — {badge.reasons.map(moduleLabel).join(", ")}
                      </li>
                    ))}
                  </ul>
                </div>
              )}

              {dirty && !impactLoading && !error && (
                <p role="status" className="text-sm text-amber-800">
                  Unsaved changes
                </p>
              )}
              {error && (
                <p role="alert" className="break-words text-sm text-red-700">
                  {error}
                </p>
              )}

              <div className="flex flex-col gap-2 sm:flex-row sm:justify-end">
                <Button
                  className="min-h-11 w-full bg-card text-foreground hover:bg-muted sm:w-auto"
                  disabled={saving}
                  onClick={cancel}
                >
                  Cancel
                </Button>
                <Button
                  className="min-h-11 w-full sm:w-auto"
                  disabled={saveDisabled}
                  onClick={() => void save()}
                >
                  {buttonLabel}
                </Button>
              </div>
            </>
          )}
        </section>
      )}
    </>
  );
}

function isPublicationView(value: unknown): value is PublicationAdminView {
  return (
    value != null &&
    typeof value === "object" &&
    "configured" in value &&
    "effective" in value &&
    "revision" in value
  );
}

function publicationStatus(
  publication: PublicationAdminView | null,
  draft: PublicationPolicy | null,
  open: boolean,
  loading: boolean,
) {
  if (loading) return "Loading publication…";
  if (!publication) return "Publication unavailable";
  if (open && draft) {
    return draft.dashboard ? "Published" : "Not published";
  }
  if (publication.effective.dashboard) return "Published";
  if (publication.configured.dashboard) return "Publication unavailable";
  return "Not published";
}

function visibilityLabel(publication: PublicationAdminView) {
  if (publication.publishable) return "Public and verified";
  if (publication.visibility !== "PUBLIC") return `${titleCase(publication.visibility)} repository`;
  return "Public, verification required";
}

function formatDate(value: string) {
  const parsed = new Date(value);
  return Number.isNaN(parsed.valueOf()) ? value : parsed.toLocaleString("en-US");
}

function blockReasonLabel(reason: string) {
  const labels: Record<string, string> = {
    RESERVED_PUBLIC_NAMESPACE: "The public owner or repository path is reserved.",
    VISIBILITY_NOT_PUBLIC: "The GitHub repository is not public.",
    VISIBILITY_NOT_VERIFIED: "Public visibility has not been verified yet.",
    VISIBILITY_VERIFICATION_EXPIRED: "Public visibility verification has expired.",
    VISIBILITY_VERIFICATION_IN_FUTURE: "Public visibility verification has an invalid timestamp.",
  };
  return labels[reason] ?? titleCase(reason);
}

function moduleLabel(reason: string) {
  const labels: Record<string, string> = {
    DASHBOARD: "Repository page",
    TRAFFIC: "Traffic",
    STATS: "Stats",
    SEARCH: "Search Visibility",
    TOPICS: "Topics Visibility",
    GROWTH_EVENTS: "Growth Events",
  };
  return labels[reason] ?? titleCase(reason);
}

function badgeType(type: string) {
  return titleCase(type.replace(/_BADGE$/, ""));
}

function titleCase(value: string) {
  return value
    .toLowerCase()
    .split(/[_\s]+/)
    .filter(Boolean)
    .map((part) => part[0]?.toUpperCase() + part.slice(1))
    .join(" ");
}

function errorMessage(error: unknown) {
  return error instanceof Error ? error.message : String(error);
}
