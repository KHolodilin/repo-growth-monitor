import { beforeEach, describe, expect, it, vi } from "vitest";
import { defaultConfig } from "./config";
import {
  BADGES_UI_COOKIE,
  BADGES_UI_STORAGE_KEY,
  BADGE_UI_TYPES,
  DEFAULT_BADGE_UI_TYPE,
  configForUiType,
  initialBadgeConfig,
  readBadgesUiPrefs,
  savedBadgeMatchesUiType,
  writeBadgesUiConfig,
} from "./prefs";
import type { BadgeRecord } from "./types";

function stubBadge(partial: Partial<BadgeRecord> & Pick<BadgeRecord, "type">): BadgeRecord {
  return {
    id: partial.id ?? 1,
    publicId: partial.publicId ?? "pub",
    ownerId: partial.ownerId ?? 1,
    repositoryId: partial.repositoryId ?? null,
    name: partial.name ?? "Badge",
    type: partial.type,
    theme: partial.theme ?? "DARK",
    period: partial.period ?? "30d",
    published: partial.published ?? true,
    version: partial.version ?? 1,
    loadCount: partial.loadCount ?? 0,
    clickCount: partial.clickCount ?? 0,
    config: partial.config ?? defaultConfig(partial.type),
  };
}

beforeEach(() => {
  document.cookie = `${BADGES_UI_COOKIE}=; path=/; max-age=0`;
  localStorage.removeItem(BADGES_UI_STORAGE_KEY);
});

describe("badges UI prefs", () => {
  it("defaults the first UI tab to Top repositories and omits View counter", () => {
    expect(DEFAULT_BADGE_UI_TYPE).toBe("TOP_REPOSITORIES");
    expect(BADGE_UI_TYPES).toEqual([
      "PROFILE",
      "PORTFOLIO_GROWTH",
      "TOP_REPOSITORIES",
      "REPOSITORY",
      "MOST_USED_LANGUAGES",
    ]);
    expect(BADGE_UI_TYPES.at(-1)).toBe("MOST_USED_LANGUAGES");
    expect(BADGE_UI_TYPES).not.toContain("VIEW_COUNTER");
    expect(initialBadgeConfig(null).type).toBe("TOP_REPOSITORIES");
  });

  it("persists selected type and toggles across reload helpers", () => {
    const profile = defaultConfig("PROFILE");
    if (profile.type !== "PROFILE") {
      throw new Error("expected profile");
    }
    writeBadgesUiConfig({ ...profile, theme: "LIGHT", format: "COMPACT" });
    const restored = initialBadgeConfig(null);
    expect(restored.type).toBe("PROFILE");
    if (restored.type !== "PROFILE") {
      throw new Error("expected profile");
    }
    expect(restored.theme).toBe("LIGHT");
    expect(restored.format).toBe("COMPACT");
    expect(readBadgesUiPrefs().type).toBe("PROFILE");
  });

  it("drops legacy Profile kit drafts and falls back to the default tab", () => {
    localStorage.setItem(
      BADGES_UI_STORAGE_KEY,
      JSON.stringify({
        type: "PROFILE_KIT",
        configs: {
          PROFILE_KIT: { type: "PROFILE_KIT", name: "Old kit" },
          PROFILE: defaultConfig("PROFILE"),
        },
      }),
    );
    const prefs = readBadgesUiPrefs();
    expect(prefs.type).toBe(DEFAULT_BADGE_UI_TYPE);
    expect(Object.keys(prefs.configs)).toEqual(["PROFILE"]);
    expect(BADGE_UI_TYPES).not.toContain("PROFILE_KIT");
  });

  it("keeps per-type configs when switching tabs", () => {
    writeBadgesUiConfig({
      ...defaultConfig("PROFILE"),
      showChange: false,
      theme: "DARK",
    } as ReturnType<typeof defaultConfig>);
    writeBadgesUiConfig(defaultConfig("TOP_REPOSITORIES"));
    const profile = configForUiType("PROFILE");
    expect(profile.type).toBe("PROFILE");
    if (profile.type !== "PROFILE") {
      throw new Error("expected profile");
    }
    expect(profile.showChange).toBe(false);
    expect(profile.theme).toBe("DARK");
  });

  it("ignores writes for non-UI badge types", () => {
    writeBadgesUiConfig(defaultConfig("VIEW_COUNTER"));
    const configs: Partial<Record<string, unknown>> = readBadgesUiPrefs().configs;
    expect(configs.VIEW_COUNTER).toBeUndefined();
  });

  it("falls back to the saved repository id when none is passed", () => {
    writeBadgesUiConfig(defaultConfig("REPOSITORY", 77));
    const next = configForUiType("REPOSITORY");
    expect(next.type).toBe("REPOSITORY");
    if (next.type !== "REPOSITORY") {
      throw new Error("expected repository");
    }
    expect(next.repositoryId).toBe(77);
  });

  it("reuses saved repository selection when switching back to Repository", () => {
    writeBadgesUiConfig(defaultConfig("REPOSITORY", 42));
    const next = configForUiType("REPOSITORY", 99);
    expect(next.type).toBe("REPOSITORY");
    if (next.type !== "REPOSITORY") {
      throw new Error("expected repository");
    }
    expect(next.repositoryId).toBe(99);
    writeBadgesUiConfig(defaultConfig("REPOSITORY", 42));
    expect(initialBadgeConfig("demo").type).toBe("REPOSITORY");
  });

  it("prefers repository deep-link over stored tab", () => {
    writeBadgesUiConfig(defaultConfig("PROFILE"));
    expect(initialBadgeConfig("edge-cache").type).toBe("REPOSITORY");
  });

  it("sanitizes malformed stored configs when reading cookies", () => {
    const messy = defaultConfig("TOP_REPOSITORIES");
    document.cookie = `${BADGES_UI_COOKIE}=${encodeURIComponent(
      JSON.stringify({
        type: "TOP_REPOSITORIES",
        configs: {
          TOP_REPOSITORIES: {
            ...messy,
            theme: "NOPE",
            period: "13m",
            type: "PROFILE",
          },
          PROFILE: null,
        },
      }),
    )}; path=/`;
    const restored = initialBadgeConfig(null);
    expect(restored.type).toBe("TOP_REPOSITORIES");
    if (restored.type !== "TOP_REPOSITORIES") {
      throw new Error("expected top");
    }
    expect(restored.period).toBe("30d");
    expect(restored.theme).toBe(messy.theme);
    expect(localStorage.getItem(BADGES_UI_STORAGE_KEY)).toBeTruthy();
  });

  it("skips null stored configs when parsing cookies", () => {
    document.cookie = `${BADGES_UI_COOKIE}=${encodeURIComponent(
      JSON.stringify({
        type: "PROFILE",
        configs: { PROFILE: defaultConfig("PROFILE"), TOP_REPOSITORIES: null },
      }),
    )}; path=/`;
    expect(initialBadgeConfig(null).type).toBe("PROFILE");
  });

  it("ignores invalid cookie payloads", () => {
    document.cookie = `${BADGES_UI_COOKIE}=${encodeURIComponent("[]")}; path=/`;
    expect(initialBadgeConfig(null).type).toBe("TOP_REPOSITORIES");
    document.cookie = `${BADGES_UI_COOKIE}=${encodeURIComponent(
      JSON.stringify({ type: "VIEW_COUNTER", configs: { VIEW_COUNTER: { type: "VIEW_COUNTER" } } }),
    )}; path=/`;
    expect(initialBadgeConfig(null).type).toBe("TOP_REPOSITORIES");
  });

  it("falls back theme and period for typed configs with invalid values", () => {
    const top = defaultConfig("TOP_REPOSITORIES");
    document.cookie = `${BADGES_UI_COOKIE}=${encodeURIComponent(
      JSON.stringify({
        type: "TOP_REPOSITORIES",
        configs: {
          TOP_REPOSITORIES: {
            ...top,
            theme: "NOPE",
            period: "13m",
          },
        },
      }),
    )}; path=/`;
    const restored = initialBadgeConfig(null);
    expect(restored.type).toBe("TOP_REPOSITORIES");
    if (restored.type !== "TOP_REPOSITORIES") {
      throw new Error("expected top");
    }
    expect(restored.theme).toBe(top.theme);
    expect(restored.period).toBe(top.period);
  });

  it("treats array and mismatched repository cookies as defaults", () => {
    document.cookie = `${BADGES_UI_COOKIE}=${encodeURIComponent(
      JSON.stringify({
        type: "TOP_REPOSITORIES",
        configs: { TOP_REPOSITORIES: [] },
      }),
    )}; path=/`;
    expect(initialBadgeConfig(null).type).toBe("TOP_REPOSITORIES");

    writeBadgesUiConfig(defaultConfig("PROFILE"));
    localStorage.removeItem(BADGES_UI_STORAGE_KEY);
    document.cookie = `${BADGES_UI_COOKIE}=${encodeURIComponent(
      JSON.stringify({
        type: "REPOSITORY",
        configs: {
          REPOSITORY: { ...defaultConfig("PROFILE"), type: "PROFILE" },
        },
      }),
    )}; path=/`;
    const next = configForUiType("REPOSITORY", 5);
    expect(next.type).toBe("REPOSITORY");
    if (next.type !== "REPOSITORY") {
      throw new Error("expected repository");
    }
    expect(next.repositoryId).toBe(5);
  });

  it("stores drafts in localStorage and clears the legacy cookie", () => {
    document.cookie = `${BADGES_UI_COOKIE}=stale; path=/`;
    writeBadgesUiConfig(defaultConfig("PROFILE"));
    expect(localStorage.getItem(BADGES_UI_STORAGE_KEY)).toContain("PROFILE");
    expect(document.cookie.includes(`${BADGES_UI_COOKIE}=`)).toBe(false);
  });

  it("clears leftover legacy cookie when localStorage already has prefs", () => {
    localStorage.setItem(
      BADGES_UI_STORAGE_KEY,
      JSON.stringify({ type: "PROFILE", configs: { PROFILE: defaultConfig("PROFILE") } }),
    );
    document.cookie = `${BADGES_UI_COOKIE}=stale-leftover; path=/`;
    expect(initialBadgeConfig(null).type).toBe("PROFILE");
    expect(document.cookie.includes(`${BADGES_UI_COOKIE}=`)).toBe(false);
  });

  it("recovers from corrupt localStorage and write failures", () => {
    localStorage.setItem(BADGES_UI_STORAGE_KEY, "{not-json");
    expect(initialBadgeConfig(null).type).toBe("TOP_REPOSITORIES");

    localStorage.setItem(BADGES_UI_STORAGE_KEY, JSON.stringify([]));
    expect(initialBadgeConfig(null).type).toBe("TOP_REPOSITORIES");

    const setItem = vi.spyOn(Storage.prototype, "setItem").mockImplementation(() => {
      throw new Error("quota");
    });
    try {
      writeBadgesUiConfig(defaultConfig("PROFILE"));
      expect(readBadgesUiPrefs().type).toBe("TOP_REPOSITORIES");
    } finally {
      setItem.mockRestore();
    }
  });

  it("filters saved badges to the active constructor tab", () => {
    const top = stubBadge({ id: 1, type: "TOP_REPOSITORIES" });
    const profile = stubBadge({ id: 2, type: "PROFILE" });
    const counter = stubBadge({ id: 3, type: "VIEW_COUNTER" });
    const repo = stubBadge({ id: 5, type: "REPOSITORY", repositoryId: 7 });

    expect(savedBadgeMatchesUiType(top, "TOP_REPOSITORIES")).toBe(true);
    expect(savedBadgeMatchesUiType(profile, "TOP_REPOSITORIES")).toBe(false);
    expect(savedBadgeMatchesUiType(profile, "PROFILE")).toBe(true);
    expect(savedBadgeMatchesUiType(counter, "PROFILE")).toBe(true);
    expect(savedBadgeMatchesUiType(repo, "REPOSITORY")).toBe(true);
  });

  it("falls back when localStorage is unavailable", () => {
    const descriptor = Object.getOwnPropertyDescriptor(globalThis, "localStorage");
    Object.defineProperty(globalThis, "localStorage", {
      configurable: true,
      value: undefined,
    });
    try {
      document.cookie = `${BADGES_UI_COOKIE}=${encodeURIComponent(
        JSON.stringify({ type: "PROFILE", configs: { PROFILE: defaultConfig("PROFILE") } }),
      )}; path=/`;
      expect(initialBadgeConfig(null).type).toBe("PROFILE");
      writeBadgesUiConfig(defaultConfig("TOP_REPOSITORIES"));
      expect(initialBadgeConfig(null).type).toBe("TOP_REPOSITORIES");
    } finally {
      if (descriptor) {
        Object.defineProperty(globalThis, "localStorage", descriptor);
      }
    }
  });
});
