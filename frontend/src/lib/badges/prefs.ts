import { readJsonCookie } from "../cookies";
import { defaultConfig } from "./config";
import {
  BADGE_PERIODS,
  BADGE_THEMES,
  type BadgeConfig,
  type BadgePeriod,
  type BadgeRecord,
  type BadgeTheme,
  type BadgeType,
} from "./types";

/** Tabs shown in the Badges UI (View counter lives under Profile). */
export const BADGE_UI_TYPES = [
  "PROFILE_KIT",
  "PROFILE",
  "REPOSITORY",
  "PORTFOLIO_GROWTH",
  "TOP_REPOSITORIES",
] as const satisfies readonly BadgeType[];

export type BadgeUiType = (typeof BADGE_UI_TYPES)[number];

/** Saved-list rows for the active constructor tab (not the full owner catalog). */
export function savedBadgeMatchesUiType(badge: BadgeRecord, uiType: BadgeUiType): boolean {
  if (uiType === "PROFILE_KIT") {
    return badge.kitId != null;
  }
  if (badge.kitId != null) {
    return false;
  }
  if (uiType === "PROFILE") {
    return badge.type === "PROFILE" || badge.type === "VIEW_COUNTER";
  }
  return badge.type === uiType;
}

/** Legacy cookie name — drafts now live in localStorage to avoid Cookie header bloat. */
export const BADGES_UI_COOKIE = "rgm-badges-ui-v1";

export const BADGES_UI_STORAGE_KEY = "rgm-badges-ui-v1";

/** New visits without a query open Top repositories (Appendix A2). */
export const DEFAULT_BADGE_UI_TYPE: BadgeUiType = "TOP_REPOSITORIES";

type BadgesUiPrefs = {
  type: BadgeUiType;
  configs: Partial<Record<BadgeUiType, BadgeConfig>>;
};

function isUiType(value: unknown): value is BadgeUiType {
  return typeof value === "string" && (BADGE_UI_TYPES as readonly string[]).includes(value);
}

function isTheme(value: unknown): value is BadgeTheme {
  return typeof value === "string" && (BADGE_THEMES as readonly string[]).includes(value);
}

function isPeriod(value: unknown): value is BadgePeriod {
  return typeof value === "string" && (BADGE_PERIODS as readonly string[]).includes(value);
}

function sanitizeConfig(type: BadgeUiType, raw: unknown): BadgeConfig {
  const base = defaultConfig(type);
  if (!raw || typeof raw !== "object" || Array.isArray(raw)) {
    return base;
  }
  const record = raw as Record<string, unknown>;
  if (record.type !== type) {
    return base;
  }
  const theme = isTheme(record.theme) ? record.theme : base.theme;
  const period = isPeriod(record.period) ? record.period : base.period;
  return { ...base, ...(record as object), type, theme, period } as BadgeConfig;
}

function parsePrefs(value: unknown): BadgesUiPrefs | null {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return null;
  }
  const record = value as { type?: unknown; configs?: unknown };
  const type = isUiType(record.type) ? record.type : DEFAULT_BADGE_UI_TYPE;
  const configs: Partial<Record<BadgeUiType, BadgeConfig>> = {};
  if (record.configs && typeof record.configs === "object" && !Array.isArray(record.configs)) {
    for (const key of BADGE_UI_TYPES) {
      const item = (record.configs as Record<string, unknown>)[key];
      if (item != null) {
        configs[key] = sanitizeConfig(key, item);
      }
    }
  }
  return { type, configs };
}

function clearLegacyCookie() {
  document.cookie = `${BADGES_UI_COOKIE}=; path=/; max-age=0; SameSite=Lax`;
}

function readStoredPrefs(): BadgesUiPrefs | null {
  if (typeof localStorage !== "undefined") {
    try {
      const raw = localStorage.getItem(BADGES_UI_STORAGE_KEY);
      if (raw) {
        const parsed = parsePrefs(JSON.parse(raw));
        if (parsed) {
          // Always drop the legacy cookie — even when localStorage already wins —
          // so a leftover bloated Cookie header cannot keep blocking Tomcat.
          clearLegacyCookie();
          return parsed;
        }
      }
    } catch {
      // Corrupt localStorage — fall through to cookie migration / defaults.
    }
  }
  const fromCookie = readJsonCookie(BADGES_UI_COOKIE, parsePrefs);
  if (fromCookie) {
    writeStoredPrefs(fromCookie);
    return fromCookie;
  }
  clearLegacyCookie();
  return null;
}

function writeStoredPrefs(prefs: BadgesUiPrefs) {
  if (typeof localStorage !== "undefined") {
    try {
      localStorage.setItem(BADGES_UI_STORAGE_KEY, JSON.stringify(prefs));
    } catch {
      // Quota / private mode — drafts are best-effort.
    }
  }
  clearLegacyCookie();
}

export function readBadgesUiPrefs(): BadgesUiPrefs {
  return (
    readStoredPrefs() ?? {
      type: DEFAULT_BADGE_UI_TYPE,
      configs: {},
    }
  );
}

export function writeBadgesUiConfig(config: BadgeConfig) {
  if (!isUiType(config.type)) {
    return;
  }
  const current = readBadgesUiPrefs();
  current.type = config.type;
  current.configs[config.type] = config;
  writeStoredPrefs(current);
}

/** Initial editor config: repository deep-link wins, else last cookie choice, else Profile kit. */
export function initialBadgeConfig(repositoryQuery: string | null): BadgeConfig {
  if (repositoryQuery) {
    const saved = readBadgesUiPrefs().configs.REPOSITORY;
    return saved
      ? sanitizeConfig("REPOSITORY", { ...saved, repositoryId: null })
      : defaultConfig("REPOSITORY");
  }
  const prefs = readBadgesUiPrefs();
  const saved = prefs.configs[prefs.type];
  return saved ? saved : defaultConfig(prefs.type);
}

export function configForUiType(
  type: BadgeUiType,
  repositoryId: number | null = null,
): BadgeConfig {
  const saved = readBadgesUiPrefs().configs[type];
  if (saved) {
    if (type === "REPOSITORY") {
      return sanitizeConfig("REPOSITORY", {
        ...saved,
        repositoryId: repositoryId ?? (saved.type === "REPOSITORY" ? saved.repositoryId : null),
      });
    }
    return saved;
  }
  return defaultConfig(type, repositoryId);
}
