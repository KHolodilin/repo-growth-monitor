import { useEffect, useRef, useState } from "react";
import { Link, Navigate, useParams, useSearchParams } from "react-router-dom";
import { useAuth } from "../lib/AuthContext";
import { BadgeClickStatistics } from "../components/badges/BadgeClickStatistics";
import { BadgeEditor } from "../components/badges/BadgeEditor";
import { BadgePreview } from "../components/badges/BadgePreview";
import { BadgeTypeSelector } from "../components/badges/BadgeTypeSelector";
import { EmbedCodePanel } from "../components/badges/EmbedCodePanel";
import type { RepoOption } from "../components/badges/RepositorySelection";
import { PageBreadcrumb } from "../components/PageBreadcrumb";
import { Button } from "../components/ui";
import { ApiError } from "../lib/api";
import {
  createBadge,
  createBadgeKit,
  deleteBadge,
  deleteBadgeKit,
  getBadgeEmbedCode,
  getBadgeKitEmbedCode,
  listOwnerBadges,
  updateBadgePublication,
  type BadgeListResponse,
} from "../lib/badges/api";
import { BADGE_TYPE_LABELS, defaultConfig } from "../lib/badges/config";
import {
  configForUiType,
  initialBadgeConfig,
  writeBadgesUiConfig,
  type BadgeUiType,
} from "../lib/badges/prefs";
import { applyIfCurrent, idlePreview, loadPreview, type PreviewState } from "../lib/badges/preview";
import type {
  BadgeConfig,
  BadgeKitRecord,
  BadgeRecord,
  SavedBadgeRef,
} from "../lib/badges/types";
import {
  findOwnerByLogin,
  findRepositoryByName,
  type CatalogRepositoryCard,
  type CursorPage,
  type OwnerCard,
} from "../lib/catalogApi";
import { api } from "../lib/api";

export function BadgesPage() {
  const { owner: ownerParam } = useParams<{ owner?: string }>();
  const [searchParams] = useSearchParams();
  const { me } = useAuth();
  const repositoryQuery = searchParams.get("repository");

  const ownerKey = ownerParam ?? "";
  const [seenOwnerKey, setSeenOwnerKey] = useState(ownerKey);
  const [ownerCard, setOwnerCard] = useState<OwnerCard | null>(null);
  const [ownerStatus, setOwnerStatus] = useState<
    "loading" | "ready" | "missing" | "error" | "forbidden" | "pick"
  >(ownerParam ? "loading" : "pick");
  const [ownerMessage, setOwnerMessage] = useState<string | null>(null);

  const [config, setConfig] = useState<BadgeConfig>(() => initialBadgeConfig(repositoryQuery));
  const [repositories, setRepositories] = useState<RepoOption[]>([]);
  const repoLoadKey = ownerCard?.ownerId ?? "";
  const [seenRepoLoadKey, setSeenRepoLoadKey] = useState(repoLoadKey);
  const [reposLoading, setReposLoading] = useState(false);

  const [preview, setPreview] = useState<PreviewState>(idlePreview());
  const previewGen = useRef(0);
  const previewAbort = useRef<AbortController | null>(null);

  const [savedKit, setSavedKit] = useState<BadgeKitRecord | null>(null);
  const [embedMarkdown, setEmbedMarkdown] = useState<string | null>(null);
  const [embedLoading, setEmbedLoading] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const [savedList, setSavedList] = useState<BadgeRecord[]>([]);
  const [statsTarget, setStatsTarget] = useState<SavedBadgeRef | null>(null);

  const needsRepository = config.type === "REPOSITORY" && config.repositoryId == null;
  const displayPreview: PreviewState = needsRepository
    ? {
        status: "empty",
        svg: null,
        contentType: null,
        message: "Select a repository to preview.",
      }
    : preview;

  if (ownerKey !== seenOwnerKey) {
    setSeenOwnerKey(ownerKey);
    setOwnerCard(null);
    setOwnerStatus(ownerParam ? "loading" : "pick");
    setOwnerMessage(null);
    setRepositories([]);
    setSavedList([]);
    setSavedKit(null);
    setEmbedMarkdown(null);
    setPreview(idlePreview());
  }

  if (repoLoadKey !== seenRepoLoadKey) {
    setSeenRepoLoadKey(repoLoadKey);
    setReposLoading(Boolean(repoLoadKey));
  }

  useEffect(() => {
    if (!ownerParam) {
      return;
    }

    let cancelled = false;
    void findOwnerByLogin(ownerParam)
      .then((card) => {
        if (cancelled) {
          return;
        }
        if (!card) {
          setOwnerCard(null);
          setOwnerStatus("missing");
          setOwnerMessage(`Owner “${ownerParam}” was not found.`);
          return;
        }
        setOwnerCard(card);
        setOwnerStatus("ready");
      })
      .catch((err: unknown) => {
        if (cancelled) {
          return;
        }
        if (err instanceof ApiError && err.status === 403) {
          setOwnerStatus("forbidden");
          setOwnerMessage(err.message);
          return;
        }
        setOwnerStatus("error");
        setOwnerMessage(err instanceof Error ? err.message : "Failed to load owner");
      });
    return () => {
      cancelled = true;
    };
  }, [ownerParam]);

  useEffect(() => {
    if (!ownerCard) {
      return;
    }
    let cancelled = false;
    void loadOwnerRepositories(ownerCard.ownerId)
      .then(async (repos) => {
        if (cancelled) {
          return;
        }
        setRepositories(repos);
        if (repositoryQuery) {
          const match =
            repos.find((repo) => repo.name.toLowerCase() === repositoryQuery.toLowerCase()) ?? null;
          if (match) {
            setConfig((current) =>
              current.type === "REPOSITORY"
                ? { ...current, repositoryId: match.id }
                : defaultConfig("REPOSITORY", match.id),
            );
          } else {
            const byName = await findRepositoryByName(ownerCard.ownerId, repositoryQuery);
            if (!cancelled && byName) {
              const option = {
                id: Number(byName.repositoryId),
                name: byName.name,
                fullName: byName.fullName,
              };
              setRepositories((prev) =>
                prev.some((item) => item.id === option.id) ? prev : [...prev, option],
              );
              setConfig((current) =>
                current.type === "REPOSITORY"
                  ? { ...current, repositoryId: option.id }
                  : defaultConfig("REPOSITORY", option.id),
              );
            }
          }
        }
      })
      .finally(() => {
        if (!cancelled) {
          setReposLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [ownerCard, repositoryQuery]);

  useEffect(() => {
    if (!ownerCard || ownerStatus !== "ready") {
      return;
    }
    let cancelled = false;
    void listOwnerBadges(ownerCard.ownerId)
      .then((page: BadgeListResponse) => {
        if (!cancelled) {
          setSavedList(page.items);
        }
      })
      .catch(() => {
        if (!cancelled) {
          setSavedList([]);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [ownerCard, ownerStatus]);

  function mergeSavedBadge(badge: BadgeRecord) {
    setSavedList((items) => {
      const index = items.findIndex((item) => item.id === badge.id);
      if (index < 0) {
        return [badge, ...items];
      }
      return items.map((item) => (item.id === badge.id ? badge : item));
    });
  }

  useEffect(() => {
    if (!ownerCard || ownerStatus !== "ready" || needsRepository) {
      return;
    }

    previewAbort.current?.abort();
    const controller = new AbortController();
    previewAbort.current = controller;
    const generation = previewGen.current + 1;
    previewGen.current = generation;

    void loadPreview(
      ownerCard.ownerId,
      config,
      generation,
      (gen, state) => applyIfCurrent(previewGen.current, gen, state, setPreview),
      controller.signal,
    );

    return () => {
      controller.abort();
    };
  }, [ownerCard, ownerStatus, config, needsRepository]);

  useEffect(() => {
    writeBadgesUiConfig(config);
  }, [config]);

  function onTypeChange(type: BadgeUiType) {
    const repoId =
      config.type === "REPOSITORY" ? config.repositoryId : (repositories[0]?.id ?? null);
    setSavedKit(null);
    setEmbedMarkdown(null);
    setConfig(configForUiType(type, type === "REPOSITORY" ? repoId : null));
  }

  function onConfigChange(next: BadgeConfig) {
    setConfig(next);
  }

  async function onSave() {
    if (!ownerCard) {
      return;
    }
    setSaving(true);
    setSaveError(null);
    try {
      if (config.type === "PROFILE_KIT") {
        const kit = await createBadgeKit(ownerCard.ownerId, { config }, crypto.randomUUID());
        setSavedKit(kit);
        setEmbedLoading(true);
        const embed = await getBadgeKitEmbedCode(kit.id);
        setEmbedMarkdown(embed.markdown);
      } else {
        if (config.type === "REPOSITORY" && config.repositoryId == null) {
          setSaveError("Select a repository before saving.");
          return;
        }
        const badge = await createBadge(ownerCard.ownerId, { config }, crypto.randomUUID());
        mergeSavedBadge(badge);
        setSavedKit(null);
        setEmbedLoading(true);
        const embed = await getBadgeEmbedCode(badge.id);
        setEmbedMarkdown(embed.markdown);
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 403) {
        setSaveError(err.message || "Admin role required");
      } else {
        setSaveError(err instanceof Error ? err.message : "Save failed");
      }
    } finally {
      setEmbedLoading(false);
      setSaving(false);
    }
  }

  async function onTogglePublication(badge: BadgeRecord) {
    try {
      const updated = await updateBadgePublication(badge.id, { published: !badge.published });
      mergeSavedBadge(updated);
    } catch (err) {
      setSaveError(err instanceof Error ? err.message : "Publication update failed");
    }
  }

  async function onDeleteBadge(badge: BadgeRecord) {
    const ok = window.confirm(`Delete badge ${badge.publicId}? Public image URLs will return 404.`);
    if (!ok) {
      return;
    }
    try {
      await deleteBadge(badge.id);
      setSavedList((prev) => prev.filter((item) => item.id !== badge.id));
      if (statsTarget?.kind === "badge" && statsTarget.id === badge.id) {
        setStatsTarget(null);
      }
      if (embedMarkdown?.includes(badge.publicId)) {
        setEmbedMarkdown(null);
      }
    } catch (err) {
      setSaveError(err instanceof Error ? err.message : "Delete failed");
    }
  }

  async function onDeleteKit() {
    if (!savedKit) {
      return;
    }
    const ok = window.confirm(
      `Delete profile kit ${savedKit.publicId}? Public image URLs for kit blocks will return 404.`,
    );
    if (!ok) {
      return;
    }
    try {
      await deleteBadgeKit(savedKit.id);
      setSavedKit(null);
      setEmbedMarkdown(null);
      if (statsTarget?.kind === "kit" && statsTarget.id === savedKit.id) {
        setStatsTarget(null);
      }
      const list = await listOwnerBadges(savedKit.ownerId);
      setSavedList(list.items);
    } catch (err) {
      setSaveError(err instanceof Error ? err.message : "Delete kit failed");
    }
  }

  if (!ownerParam && me.ownerLogin) {
    const query = searchParams.toString();
    return (
      <Navigate
        to={`/admin/owners/${encodeURIComponent(me.ownerLogin)}/badges${query ? `?${query}` : ""}`}
        replace
      />
    );
  }

  if (ownerStatus === "pick") {
    return (
      <div className="space-y-6">
        <PageBreadcrumb items={[{ label: "Home", to: "/" }, { label: "Badges" }]} />
        <p role="alert" className="text-sm text-muted-foreground">
          Admin owner is not configured. Track repositories for your GitHub owner, then reopen
          Badges.
        </p>
      </div>
    );
  }

  if (ownerStatus === "loading") {
    return (
      <div className="space-y-6">
        <PageBreadcrumb
          items={[
            { label: "Home", to: "/" },
            { label: ownerParam ?? "…", to: ownerParam ? `/${ownerParam}` : undefined },
            { label: "Badges" },
          ]}
        />
        <p role="status" className="text-sm text-muted-foreground">
          Loading owner…
        </p>
      </div>
    );
  }

  if (ownerStatus === "forbidden" || ownerStatus === "error" || ownerStatus === "missing") {
    return (
      <div className="space-y-6">
        <PageBreadcrumb
          items={[
            { label: "Home", to: "/" },
            { label: ownerParam ?? "Owner", to: ownerParam ? `/${ownerParam}` : undefined },
            { label: "Badges" },
          ]}
        />
        <p
          role="alert"
          className={
            ownerStatus === "forbidden"
              ? "rounded-md border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-950"
              : "rounded-md border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-900"
          }
        >
          {ownerMessage}
        </p>
        {me.ownerLogin && (
          <Link
            className="text-sm font-medium text-primary hover:underline"
            to={`/admin/owners/${encodeURIComponent(me.ownerLogin)}/badges`}
          >
            Open my badges
          </Link>
        )}
      </div>
    );
  }

  const login = ownerCard?.login ?? ownerParam ?? "";

  return (
    <div className="space-y-6">
      <PageBreadcrumb
        items={[{ label: "Home", to: "/" }, { label: login, to: `/${login}` }, { label: "Badges" }]}
      />

      <BadgeTypeSelector
        value={config.type === "VIEW_COUNTER" ? "PROFILE" : config.type}
        onChange={onTypeChange}
      />

      <div className="grid gap-8 lg:grid-cols-2">
        <section className="space-y-4" aria-label="Badge settings">
          <BadgeEditor
            config={config}
            repositories={repositories}
            repositoriesLoading={reposLoading}
            onChange={onConfigChange}
          />
          <div className="flex flex-wrap items-center gap-2">
            <Button type="button" disabled={saving} onClick={() => void onSave()}>
              {saving ? "Saving…" : "Save"}
            </Button>
            {saveError && (
              <p role="alert" className="text-sm text-red-700">
                {saveError}
              </p>
            )}
          </div>
        </section>

        <div className="space-y-6">
          <BadgePreview
            status={displayPreview.status}
            svg={displayPreview.svg}
            contentType={displayPreview.contentType}
            message={displayPreview.message}
          />
          <EmbedCodePanel markdown={embedMarkdown} loading={embedLoading} />
        </div>
      </div>

      {savedList.length > 0 && (
        <section className="space-y-3" aria-label="Saved badges">
          <h2 className="text-sm font-medium text-foreground">Saved badges</h2>
          <ul className="divide-y rounded-md border">
            {savedList.map((badge) => (
              <li
                key={badge.id}
                className="flex flex-wrap items-center justify-between gap-2 px-3 py-2 text-sm"
              >
                <span>
                  {BADGE_TYPE_LABELS[badge.type]} · {badge.publicId}
                  {!badge.published && (
                    <span className="ml-2 text-xs text-muted-foreground">(unpublished)</span>
                  )}
                </span>
                <span className="flex flex-wrap gap-2">
                  <Button
                    type="button"
                    className="bg-muted px-2 py-1 text-foreground hover:bg-muted/80"
                    onClick={() =>
                      setStatsTarget({
                        kind: "badge",
                        id: badge.id,
                        label: `${BADGE_TYPE_LABELS[badge.type]} (${badge.publicId})`,
                      })
                    }
                  >
                    Click statistics
                  </Button>
                  <Button
                    type="button"
                    className="bg-muted px-2 py-1 text-foreground hover:bg-muted/80"
                    onClick={() => void onTogglePublication(badge)}
                  >
                    {badge.published ? "Unpublish" : "Publish"}
                  </Button>
                  <Button
                    type="button"
                    className="bg-muted px-2 py-1 text-foreground hover:bg-muted/80"
                    onClick={() => void onDeleteBadge(badge)}
                  >
                    Delete
                  </Button>
                </span>
              </li>
            ))}
          </ul>
        </section>
      )}

      {savedKit && (
        <div className="flex flex-wrap justify-end gap-2">
          <Button
            type="button"
            className="bg-muted text-foreground hover:bg-muted/80"
            onClick={() =>
              setStatsTarget({
                kind: "kit",
                id: savedKit.id,
                label: `Profile kit (${savedKit.publicId})`,
              })
            }
          >
            Kit click statistics
          </Button>
          <Button
            type="button"
            className="bg-muted text-foreground hover:bg-muted/80"
            onClick={() => void onDeleteKit()}
          >
            Delete kit
          </Button>
        </div>
      )}

      {statsTarget && (
        <BadgeClickStatistics target={statsTarget} onClose={() => setStatsTarget(null)} />
      )}
    </div>
  );
}

async function loadOwnerRepositories(ownerId: string): Promise<RepoOption[]> {
  const options: RepoOption[] = [];
  let cursor: string | null = null;
  do {
    const url: string =
      cursor == null
        ? `/api/v1/owners/${encodeURIComponent(ownerId)}/repositories?limit=100`
        : `/api/v1/owners/${encodeURIComponent(ownerId)}/repositories?limit=100&cursor=${encodeURIComponent(cursor)}`;
    const page: CursorPage<CatalogRepositoryCard> =
      await api<CursorPage<CatalogRepositoryCard>>(url);
    for (const card of page.items) {
      options.push({
        id: Number(card.repositoryId),
        name: card.name,
        fullName: card.fullName,
      });
    }
    cursor = page.nextCursor;
  } while (cursor);
  return options;
}
