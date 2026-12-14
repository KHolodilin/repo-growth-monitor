import { beforeEach, describe, expect, it } from "vitest";
import {
  BADGE_TYPE_LABELS,
  defaultConfig,
  defaultNameForType,
  usesLanguagesOptions,
  usesPeriod,
  usesTopOptions,
} from "./config";
import {
  BADGE_UI_TYPES,
  BADGES_UI_STORAGE_KEY,
  configForUiType,
  readBadgesUiPrefs,
  savedBadgeMatchesUiType,
  writeBadgesUiConfig,
} from "./prefs";
import { BADGE_TYPES, type BadgeRecord, type MostUsedLanguagesConfig } from "./types";
import { toBadgeUpsertBody } from "./upsert";

describe("Most used languages badge config", () => {
  beforeEach(() => {
    localStorage.removeItem(BADGES_UI_STORAGE_KEY);
  });

  it("is the last badge type and the last constructor tab labelled Languages", () => {
    expect(BADGE_TYPES.at(-1)).toBe("MOST_USED_LANGUAGES");
    expect(BADGE_UI_TYPES.at(-1)).toBe("MOST_USED_LANGUAGES");
    expect(BADGE_UI_TYPES.indexOf("MOST_USED_LANGUAGES")).toBeGreaterThan(
      BADGE_UI_TYPES.indexOf("REPOSITORY"),
    );
    expect(BADGE_TYPE_LABELS.MOST_USED_LANGUAGES).toBe("Languages");
  });

  it("defaults to Top 3 with owner shown and a fixed product name", () => {
    expect(defaultConfig("MOST_USED_LANGUAGES")).toMatchObject({
      type: "MOST_USED_LANGUAGES",
      name: "Most used languages",
      count: 3,
      showOwner: true,
      theme: "DARK",
    });
    expect(defaultNameForType("MOST_USED_LANGUAGES")).toBe("Most used languages");
  });

  it("uses its own option panel, not Top repositories options or a period", () => {
    const config = defaultConfig("MOST_USED_LANGUAGES");
    expect(usesLanguagesOptions(config)).toBe(true);
    expect(usesTopOptions(config)).toBe(false);
    expect(usesPeriod(config)).toBe(false);
    expect(usesLanguagesOptions(defaultConfig("TOP_REPOSITORIES"))).toBe(false);
  });

  it("sends only the fields the backend needs, mapping count to topCount", () => {
    const config = {
      ...(defaultConfig("MOST_USED_LANGUAGES") as MostUsedLanguagesConfig),
      count: 10 as const,
      showOwner: false,
      theme: "AUTO" as const,
    };
    const body = toBadgeUpsertBody(config, { version: 4 });
    expect(body).toEqual({
      type: "MOST_USED_LANGUAGES",
      theme: "AUTO",
      period: "30d",
      name: "Most used languages",
      showOwner: false,
      topCount: 10,
      version: 4,
    });
  });

  it("persists the Languages draft and restores it for its tab", () => {
    const config = {
      ...(defaultConfig("MOST_USED_LANGUAGES") as MostUsedLanguagesConfig),
      count: 5 as const,
    };
    writeBadgesUiConfig(config);
    expect(readBadgesUiPrefs().type).toBe("MOST_USED_LANGUAGES");
    expect(configForUiType("MOST_USED_LANGUAGES")).toMatchObject({
      type: "MOST_USED_LANGUAGES",
      count: 5,
    });
    expect(configForUiType("TOP_REPOSITORIES").type).toBe("TOP_REPOSITORIES");
  });

  it("lists only languages badges under the Languages tab", () => {
    const badge = (type: BadgeRecord["type"]) => ({ type }) as BadgeRecord;
    expect(savedBadgeMatchesUiType(badge("MOST_USED_LANGUAGES"), "MOST_USED_LANGUAGES")).toBe(true);
    expect(savedBadgeMatchesUiType(badge("TOP_REPOSITORIES"), "MOST_USED_LANGUAGES")).toBe(false);
    expect(savedBadgeMatchesUiType(badge("MOST_USED_LANGUAGES"), "PROFILE")).toBe(false);
  });
});
