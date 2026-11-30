import { beforeEach, describe, expect, it } from "vitest";
import { defaultConfig } from "./config";
import {
  BADGES_UI_COOKIE,
  BADGE_UI_TYPES,
  DEFAULT_BADGE_UI_TYPE,
  configForUiType,
  initialBadgeConfig,
  readBadgesUiPrefs,
  writeBadgesUiConfig,
} from "./prefs";

beforeEach(() => {
  document.cookie = `${BADGES_UI_COOKIE}=; path=/; max-age=0`;
});

describe("badges UI prefs", () => {
  it("defaults the first UI tab to Top repositories and omits View counter", () => {
    expect(DEFAULT_BADGE_UI_TYPE).toBe("TOP_REPOSITORIES");
    expect(BADGE_UI_TYPES).not.toContain("VIEW_COUNTER");
    expect(initialBadgeConfig(null).type).toBe("TOP_REPOSITORIES");
  });

  it("persists selected type and toggles across reload helpers", () => {
    const kit = defaultConfig("PROFILE_KIT");
    if (kit.type !== "PROFILE_KIT") {
      throw new Error("expected kit");
    }
    writeBadgesUiConfig({
      ...kit,
      blocks: { ...kit.blocks, portfolioGrowth: false },
      theme: "DARK",
    });
    const restored = initialBadgeConfig(null);
    expect(restored.type).toBe("PROFILE_KIT");
    if (restored.type !== "PROFILE_KIT") {
      throw new Error("expected kit");
    }
    expect(restored.theme).toBe("DARK");
    expect(restored.blocks.portfolioGrowth).toBe(false);
    expect(readBadgesUiPrefs().type).toBe("PROFILE_KIT");
  });

  it("keeps per-type configs when switching tabs", () => {
    writeBadgesUiConfig({ ...defaultConfig("PROFILE"), showChange: false, theme: "DARK" });
    writeBadgesUiConfig(defaultConfig("TOP_REPOSITORIES"));
    const profile = configForUiType("PROFILE");
    expect(profile.type).toBe("PROFILE");
    if (profile.type !== "PROFILE") {
      throw new Error("expected profile");
    }
    expect(profile.showChange).toBe(false);
    expect(profile.theme).toBe("DARK");
  });

  it("prefers repository deep-link over stored tab", () => {
    writeBadgesUiConfig(defaultConfig("PROFILE_KIT"));
    expect(initialBadgeConfig("edge-cache").type).toBe("REPOSITORY");
  });

  it("ignores invalid cookie payloads", () => {
    document.cookie = `${BADGES_UI_COOKIE}=${encodeURIComponent("[]")}; path=/`;
    expect(initialBadgeConfig(null).type).toBe("TOP_REPOSITORIES");
    document.cookie = `${BADGES_UI_COOKIE}=${encodeURIComponent(
      JSON.stringify({ type: "VIEW_COUNTER", configs: { VIEW_COUNTER: { type: "VIEW_COUNTER" } } }),
    )}; path=/`;
    expect(initialBadgeConfig(null).type).toBe("TOP_REPOSITORIES");
  });
});
