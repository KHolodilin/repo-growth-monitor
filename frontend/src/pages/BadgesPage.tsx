import { MoreHorizontal, Pencil, Copy } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { Link, Navigate, useParams, useSearchParams } from "react-router-dom";
import { useAuth } from "../lib/AuthContext";
import { BadgeClickStatistics } from "../components/badges/BadgeClickStatistics";
import { BadgeEditor } from "../components/badges/BadgeEditor";
import { BadgePreview } from "../components/badges/BadgePreview";
import { BadgeTypeSelector } from "../components/badges/BadgeTypeSelector";
import { EmbedCodePanel } from "../components/badges/EmbedCodePanel";
import type { RepoOption } from "../components/badges/RepositorySelection";
import { ThemeSelector } from "../components/badges/ThemeSelector";
import { Button, Card } from "../components/ui";
import { ApiError } from "../lib/api";
import {
  copyText,
  createBadge,
  createBadgeKit,
  deleteBadge,
  deleteBadgeKit,
  getBadge,
  getBadgeEmbedCode,
  getBadgeKitEmbedCode,
  listOwnerBadges,
  updateBadge,
  updateBadgePublication,
  type BadgeListResponse,
} from "../lib/badges/api";
import { BADGE_TYPE_LABELS, defaultConfig, defaultNameForType } from "../lib/badges/config";
import {
  configForUiType,
  initialBadgeConfig,
  writeBadgesUiConfig,
  type BadgeUiType,
} from "../lib/badges/prefs";
import { applyIfCurrent, idlePreview, loadPreview, type PreviewState } from "../lib/badges/preview";
import type { BadgeConfig, BadgeKitRecord, BadgeRecord, SavedBadgeRef } from "../lib/badges/types";
import {
  findOwnerByLogin,
  findRepositoryByName,
  type CatalogRepositoryCard,
  type CursorPage,
  type OwnerCard,
} from "../lib/catalogApi";
import { api } from "../lib/api";

type EditTarget = { kind: "badge"; id: number; version: number; publicId: string } | null;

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
  const [nameTouched, setNameTouched] = useState(false);
  const [repositories, setRepositories] = useState<RepoOption[]>([]);
  const repoLoadKey = ownerCard?.ownerId ?? "";
  const [seenRepoLoadKey, setSeenRepoLoadKey] = useState(repoLoadKey);
  const [reposLoading, setReposLoading] = useState(false);

  const [preview, setPreview] = useState<PreviewState>(idlePreview());
  const previewGen = useRef(0);
  const previewAbort = useRef<AbortController | null>(null);
  const [previewAs, setPreviewAs] = useState<"LIGHT" | "DARK">("DARK");

  const [savedKit, setSavedKit] = useState<BadgeKitRecord | null>(null);
  const [editTarget, setEditTarget] = useState<EditTarget>(null);
  const [embedMarkdown, setEmbedMarkdown] = useState<string | null>(null);
  const [embedLoading, setEmbedLoading] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [toast, setToast] = useState<string | null>(null);

  const [savedList, setSavedList] = useState<BadgeRecord[]>([]);
  const [savedListError, setSavedListError] = useState<string | null>(null);
  const [statsTarget, setStatsTarget] = useState<SavedBadgeRef | null>(null);
  const [menuBadgeId, setMenuBadgeId] = useState<number | null>(null);

  const needsRepository = config.type === "REPOSITORY" && config.repositoryId == null;
  const nameOk = Boolean(config.name.trim()) && config.name.trim().length <= 80;
  const manualOverLimit =
    config.type === "TOP_REPOSITORIES" &&
    config.selection === "MANUAL" &&
    config.repositoryIds.length > config.count;
  const manualEmpty =
    config.type === "TOP_REPOSITORIES" &&
    config.selection === "MANUAL" &&
    config.repositoryIds.length === 0;
  const canSave =
    Boolean(ownerCard) && nameOk && !needsRepository && !manualOverLimit && !manualEmpty && !saving;

  const displayPreview: PreviewState = needsRepository
    ? {
        status: "empty",
        svg: null,
        contentType: null,
        message: "Select a repository",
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
    setEditTarget(null);
    setEmbedMarkdown(null);
    setPreview(idlePreview());
    setNameTouched(false);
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
          setOwnerMessage(err.message.trim() || "Admin role required");
          return;
        }
        setOwnerStatus("error");
        const detail = err instanceof Error ? err.message.trim() : "";
        setOwnerMessage(detail || "Failed to load owner");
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
            setNameTouched(false);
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
              setNameTouched(false);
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

  async function refreshSavedList(ownerId: string | number) {
    setSavedListError(null);
    try {
      const page: BadgeListResponse = await listOwnerBadges(ownerId);
      setSavedList(page.items);
    } catch (err) {
      setSavedList([]);
      setSavedListError(err instanceof Error ? err.message : "Failed to load saved badges");
    }
  }

  useEffect(() => {
    if (!ownerCard || ownerStatus !== "ready") {
      return;
    }
    let cancelled = false;
    const ownerId = ownerCard.ownerId;
    void listOwnerBadges(ownerId)
      .then((page) => {
        if (cancelled) {
          return;
        }
        setSavedListError(null);
        setSavedList(page.items);
      })
      .catch((err: unknown) => {
        if (cancelled) {
          return;
        }
        setSavedList([]);
        setSavedListError(err instanceof Error ? err.message : "Failed to load saved badges");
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

    const previewConfig = config.theme === "AUTO" ? { ...config, theme: previewAs } : config;

    void loadPreview(
      ownerCard.ownerId,
      previewConfig,
      generation,
      (gen, state) => applyIfCurrent(previewGen.current, gen, state, setPreview),
      controller.signal,
    );

    return () => {
      controller.abort();
    };
  }, [ownerCard, ownerStatus, config, needsRepository, previewAs]);

  useEffect(() => {
    writeBadgesUiConfig(config);
  }, [config]);

  function onTypeChange(type: BadgeUiType) {
    if (editTarget) {
      const ok = window.confirm("Switching type creates a new badge. Discard current edit?");
      if (!ok) {
        return;
      }
    }
    const repoId =
      config.type === "REPOSITORY" ? config.repositoryId : (repositories[0]?.id ?? null);
    setSavedKit(null);
    setEditTarget(null);
    setEmbedMarkdown(null);
    setNameTouched(false);
    setConfig(configForUiType(type, type === "REPOSITORY" ? repoId : null));
  }

  function onConfigChange(next: BadgeConfig) {
    setConfig(next);
  }

  function startNewBadge() {
    setEditTarget(null);
    setSavedKit(null);
    setEmbedMarkdown(null);
    setNameTouched(false);
    setConfig(defaultConfig(config.type === "VIEW_COUNTER" ? "PROFILE" : config.type));
  }

  async function onSave() {
    if (!ownerCard || !canSave) {
      return;
    }
    setSaving(true);
    setSaveError(null);
    try {
      if (config.type === "PROFILE_KIT") {
        const kit = await createBadgeKit(ownerCard.ownerId, { config }, crypto.randomUUID());
        setSavedKit(kit);
        setEditTarget(null);
        setEmbedLoading(true);
        try {
          const embed = await getBadgeKitEmbedCode(kit.id);
          setEmbedMarkdown(embed.markdown);
          setToast("Badge saved");
        } catch {
          setEmbedMarkdown(null);
          setToast("Badge saved. Could not load Markdown. Retry.");
        }
      } else if (editTarget) {
        const badge = await updateBadge(editTarget.id, {
          config,
          version: editTarget.version,
        });
        mergeSavedBadge(badge);
        setEditTarget({
          kind: "badge",
          id: badge.id,
          version: badge.version,
          publicId: badge.publicId,
        });
        setEmbedLoading(true);
        try {
          const embed = await getBadgeEmbedCode(badge.id);
          setEmbedMarkdown(embed.markdown ?? badge.embedCode ?? null);
          setToast("Badge saved");
        } catch {
          setEmbedMarkdown(badge.embedCode ?? null);
          setToast("Badge saved. Could not load Markdown. Retry.");
        }
      } else {
        const badge = await createBadge(ownerCard.ownerId, { config }, crypto.randomUUID());
        mergeSavedBadge(badge);
        setSavedKit(null);
        setEditTarget({
          kind: "badge",
          id: badge.id,
          version: badge.version,
          publicId: badge.publicId,
        });
        setEmbedLoading(true);
        try {
          const embed = await getBadgeEmbedCode(badge.id);
          setEmbedMarkdown(embed.markdown ?? badge.embedCode ?? null);
          setToast("Badge saved");
        } catch {
          setEmbedMarkdown(badge.embedCode ?? null);
          setToast("Badge saved. Could not load Markdown. Retry.");
        }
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
      window.setTimeout(() => setToast(null), 2500);
    }
  }

  async function onEditBadge(badge: BadgeRecord) {
    try {
      const fresh = await getBadge(badge.id);
      const nextConfig = normalizeLoadedConfig(fresh);
      setConfig(nextConfig);
      setNameTouched(true);
      setEditTarget({
        kind: "badge",
        id: fresh.id,
        version: fresh.version,
        publicId: fresh.publicId,
      });
      setSavedKit(null);
      setEmbedMarkdown(fresh.embedCode ?? null);
      setMenuBadgeId(null);
    } catch (err) {
      setSaveError(err instanceof Error ? err.message : "Failed to load badge");
    }
  }

  async function onCopySavedMarkdown(badge: BadgeRecord) {
    try {
      const embed = badge.embedCode
        ? { markdown: badge.embedCode }
        : await getBadgeEmbedCode(badge.id);
      const ok = await copyText(embed.markdown);
      setToast(ok ? "Copied" : "Could not copy Markdown");
      window.setTimeout(() => setToast(null), 2000);
    } catch (err) {
      setSaveError(err instanceof Error ? err.message : "Copy failed");
    }
    setMenuBadgeId(null);
  }

  function onCancelEdit() {
    if (!editTarget) {
      return;
    }
    const saved = savedList.find((item) => item.id === editTarget.id);
    if (saved) {
      setConfig(normalizeLoadedConfig(saved));
      setEmbedMarkdown(saved.embedCode ?? null);
      setNameTouched(true);
    }
  }

  async function onTogglePublication(badge: BadgeRecord) {
    setMenuBadgeId(null);
    try {
      const updated = await updateBadgePublication(badge.id, { published: !badge.published });
      mergeSavedBadge(updated);
    } catch (err) {
      setSaveError(err instanceof Error ? err.message : "Publication update failed");
    }
  }

  async function onDeleteBadge(badge: BadgeRecord) {
    setMenuBadgeId(null);
    const label = badge.name?.trim() || badge.publicId;
    const ok = window.confirm(`Delete “${label}”? Public image URLs will stop working.`);
    if (!ok) {
      return;
    }
    try {
      await deleteBadge(badge.id);
      setSavedList((prev) => prev.filter((item) => item.id !== badge.id));
      if (statsTarget?.kind === "badge" && statsTarget.id === badge.id) {
        setStatsTarget(null);
      }
      if (editTarget?.id === badge.id) {
        setEditTarget(null);
        setEmbedMarkdown(null);
        startNewBadge();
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
      await refreshSavedList(savedKit.ownerId);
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
        <ConstructorBreadcrumb owner={null} />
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
        <ConstructorBreadcrumb owner={ownerParam ?? "…"} />
        <p role="status" className="text-sm text-muted-foreground">
          Loading owner…
        </p>
      </div>
    );
  }

  if (ownerStatus === "forbidden" || ownerStatus === "error" || ownerStatus === "missing") {
    const alertText =
      ownerMessage?.trim() ||
      (ownerStatus === "forbidden"
        ? "Admin role required"
        : ownerStatus === "missing"
          ? `Owner “${ownerParam ?? "unknown"}” was not found.`
          : "Failed to load owner");
    return (
      <div className="space-y-6">
        <ConstructorBreadcrumb owner={ownerParam ?? "Owner"} />
        <p
          role="alert"
          className={
            ownerStatus === "forbidden"
              ? "rounded-md border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-950"
              : "rounded-md border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-900"
          }
        >
          {alertText}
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
  const editing = Boolean(editTarget);

  return (
    <div className="-mx-4 space-y-6 bg-[#f4f5f7] px-4 py-4 sm:-mx-6 sm:px-6 md:rounded-xl">
      <ConstructorBreadcrumb owner={login} ownerTo={`/${login}`} />

      <div className="space-y-1">
        <h1 className="text-2xl font-semibold tracking-tight text-foreground">
          Create a README badge
        </h1>
        <p className="text-sm text-muted-foreground">A live image of your repository portfolio.</p>
      </div>

      <BadgeTypeSelector
        value={config.type === "VIEW_COUNTER" ? "PROFILE" : config.type}
        onChange={onTypeChange}
      />

      {editing && (
        <div className="flex flex-wrap items-center justify-between gap-2 text-sm">
          <p className="text-muted-foreground">
            Editing: <span className="font-medium text-foreground">{config.name}</span>
          </p>
          <Button
            type="button"
            className="border border-border bg-card text-foreground hover:bg-muted"
            onClick={startNewBadge}
          >
            New badge
          </Button>
        </div>
      )}

      <div className="grid gap-6 lg:grid-cols-2">
        <div className="space-y-4">
          <Card aria-label="Badge details" className="space-y-4">
            <BadgeEditor
              config={config}
              repositories={repositories}
              repositoriesLoading={reposLoading}
              nameTouched={nameTouched}
              onChange={onConfigChange}
              onNameTouched={() => setNameTouched(true)}
            />
          </Card>

          <Card aria-label="Appearance" className="space-y-4">
            <ThemeSelector
              theme={config.theme}
              onTheme={(theme) => setConfig({ ...config, theme })}
              previewAs={previewAs}
              onPreviewAs={setPreviewAs}
            />
            <div className="space-y-2">
              <div className="flex flex-wrap gap-2">
                <Button
                  type="button"
                  className="w-full"
                  disabled={!canSave}
                  onClick={() => void onSave()}
                >
                  {saving ? "Saving…" : editing ? "Save changes" : "Save badge & get Markdown"}
                </Button>
                {editing && (
                  <Button
                    type="button"
                    className="w-full border border-border bg-card text-foreground hover:bg-muted"
                    onClick={onCancelEdit}
                  >
                    Cancel
                  </Button>
                )}
              </div>
              <p className="text-xs text-muted-foreground">
                Saves a stable image URL for your README.
              </p>
              {saveError && (
                <p role="alert" className="text-sm text-red-700">
                  {saveError}
                </p>
              )}
            </div>
          </Card>
        </div>

        <div className="space-y-4">
          <BadgePreview
            status={displayPreview.status}
            svg={displayPreview.svg}
            contentType={displayPreview.contentType}
            message={displayPreview.message}
            onRetry={() => {
              setConfig({ ...config });
            }}
          />
          <EmbedCodePanel
            markdown={embedMarkdown}
            loading={embedLoading}
            caption={
              config.type === "PROFILE_KIT"
                ? "One Markdown snippet, separate images that wrap naturally."
                : "One SVG image. The ranking updates automatically."
            }
          />
        </div>
      </div>

      <Card aria-label="Saved badges" className="space-y-3">
        <h2 className="text-sm font-medium text-foreground">
          Saved badges{savedList.length > 0 ? ` (${savedList.length})` : ""}
        </h2>
        {savedListError && (
          <div className="space-y-2">
            <p role="alert" className="text-sm text-red-700">
              {savedListError}
            </p>
            <Button
              type="button"
              className="border border-border bg-card text-foreground hover:bg-muted"
              onClick={() => ownerCard && void refreshSavedList(ownerCard.ownerId)}
            >
              Retry
            </Button>
          </div>
        )}
        {!savedListError && savedList.length === 0 && (
          <p className="text-sm text-muted-foreground">No saved badges yet.</p>
        )}
        {savedList.length > 0 && (
          <ul className="space-y-3">
            {savedList.map((badge) => (
              <li
                key={badge.id}
                className="flex flex-wrap items-center justify-between gap-3 rounded-lg border px-3 py-3"
              >
                <div className="min-w-0 space-y-1">
                  <p className="truncate text-sm font-medium text-foreground">
                    {badge.name?.trim() || defaultNameForType(badge.type)}
                  </p>
                  <p className="text-xs text-muted-foreground">
                    {BADGE_TYPE_LABELS[badge.type]}
                    {badge.config &&
                    "ranking" in badge.config &&
                    (badge.config as { ranking?: string }).ranking
                      ? ` · ${String((badge.config as { ranking?: string }).ranking)}`
                      : ""}
                    {` · ${badge.publicId}`}
                  </p>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <span
                    className={
                      badge.published
                        ? "rounded-full bg-emerald-100 px-2.5 py-0.5 text-xs font-medium text-emerald-800"
                        : "rounded-full bg-muted px-2.5 py-0.5 text-xs font-medium text-muted-foreground"
                    }
                  >
                    {badge.published ? "Published" : "Unpublished"}
                  </span>
                  <Button
                    type="button"
                    className="gap-1.5 border border-border bg-card px-2.5 py-1.5 text-foreground hover:bg-muted"
                    onClick={() => void onEditBadge(badge)}
                  >
                    <Pencil className="h-3.5 w-3.5" aria-hidden="true" />
                    Edit
                  </Button>
                  <Button
                    type="button"
                    className="gap-1.5 border border-border bg-card px-2.5 py-1.5 text-foreground hover:bg-muted"
                    onClick={() => void onCopySavedMarkdown(badge)}
                  >
                    <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                    Copy Markdown
                  </Button>
                  <div className="relative">
                    <Button
                      type="button"
                      className="border border-border bg-card px-2 py-1.5 text-foreground hover:bg-muted"
                      aria-label={`More actions for ${badge.publicId}`}
                      aria-expanded={menuBadgeId === badge.id}
                      onClick={() =>
                        setMenuBadgeId((current) => (current === badge.id ? null : badge.id))
                      }
                    >
                      <MoreHorizontal className="h-4 w-4" aria-hidden="true" />
                    </Button>
                    {menuBadgeId === badge.id && (
                      <div className="absolute right-0 z-10 mt-1 min-w-[10rem] rounded-md border bg-card py-1 shadow-md">
                        <button
                          type="button"
                          className="block w-full px-3 py-1.5 text-left text-sm hover:bg-muted"
                          onClick={() => {
                            setMenuBadgeId(null);
                            setStatsTarget({
                              kind: "badge",
                              id: badge.id,
                              label: `${badge.name?.trim() || BADGE_TYPE_LABELS[badge.type]} (${badge.publicId})`,
                            });
                          }}
                        >
                          Click statistics
                        </button>
                        <button
                          type="button"
                          className="block w-full px-3 py-1.5 text-left text-sm hover:bg-muted"
                          onClick={() => void onTogglePublication(badge)}
                        >
                          {badge.published ? "Unpublish" : "Publish"}
                        </button>
                        <button
                          type="button"
                          className="block w-full px-3 py-1.5 text-left text-sm text-red-700 hover:bg-muted"
                          onClick={() => void onDeleteBadge(badge)}
                        >
                          Delete
                        </button>
                      </div>
                    )}
                  </div>
                </div>
              </li>
            ))}
          </ul>
        )}
      </Card>

      {savedKit && (
        <div className="flex flex-wrap justify-end gap-2">
          <Button
            type="button"
            className="border border-border bg-card text-foreground hover:bg-muted"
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
            className="border border-border bg-card text-foreground hover:bg-muted"
            onClick={() => void onDeleteKit()}
          >
            Delete kit
          </Button>
        </div>
      )}

      {toast && (
        <p
          role="status"
          className="fixed right-4 bottom-4 z-20 rounded-md bg-foreground px-3 py-2 text-sm text-background shadow-lg"
        >
          {toast}
        </p>
      )}

      {statsTarget && (
        <BadgeClickStatistics target={statsTarget} onClose={() => setStatsTarget(null)} />
      )}
    </div>
  );
}

function ConstructorBreadcrumb({ owner, ownerTo }: { owner: string | null; ownerTo?: string }) {
  return (
    <nav
      className="flex flex-wrap items-center text-sm text-muted-foreground"
      aria-label="Breadcrumb"
    >
      <Link className="hover:text-foreground" to="/">
        Home
      </Link>
      {owner != null && (
        <>
          <span className="mx-2" aria-hidden="true">
            /
          </span>
          {ownerTo ? (
            <Link className="hover:text-foreground" to={ownerTo}>
              {owner}
            </Link>
          ) : (
            <span>{owner}</span>
          )}
        </>
      )}
      <span className="mx-2" aria-hidden="true">
        /
      </span>
      <span className="text-foreground">Badges</span>
    </nav>
  );
}

function normalizeLoadedConfig(badge: BadgeRecord): BadgeConfig {
  const raw = badge.config as Record<string, unknown> & {
    selectionMode?: string;
    selection?: string;
    rankBy?: string;
    ranking?: string;
    count?: number;
    showOwner?: boolean;
    showPortfolioTotal?: boolean;
    showComparisonBars?: boolean;
    name?: string;
  };
  const base = defaultConfig(badge.type, badge.repositoryId);
  const merged = {
    ...base,
    ...raw,
    type: badge.type,
    theme: badge.theme,
    period: badge.period,
    name: badge.name?.trim() || raw.name || defaultNameForType(badge.type),
    showOwner: raw.showOwner ?? true,
  } as BadgeConfig;

  if (merged.type === "TOP_REPOSITORIES") {
    const selection = (raw.selection ??
      (raw.selectionMode === "MANUAL" ? "MANUAL" : "AUTO")) as typeof merged.selection;
    const ranking = (raw.ranking ??
      (raw.rankBy === "UNIQUE_CONTRIBUTORS" ? "CONTRIBUTORS" : raw.rankBy) ??
      "STARS") as typeof merged.ranking;
    return {
      ...merged,
      selection,
      ranking,
      count: (raw.count as typeof merged.count) ?? merged.count,
      showPortfolioTotal: raw.showPortfolioTotal ?? true,
      showComparisonBars: raw.showComparisonBars ?? true,
    };
  }
  return merged;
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
