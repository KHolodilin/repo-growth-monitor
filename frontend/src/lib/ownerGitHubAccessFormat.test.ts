import { describe, expect, it } from "vitest";
import type { OwnerGitHubAccessConnection, OwnerGitHubCheck } from "./ownerGitHubAccessApi";
import {
  formatExpires,
  formatLastChecked,
  mergeCheckIntoConnection,
  statusCopy,
} from "./ownerGitHubAccessFormat";

const baseCheck = (overrides: Partial<OwnerGitHubCheck> = {}): OwnerGitHubCheck => ({
  id: "c1",
  credentialVersion: 1,
  state: "SUCCEEDED",
  checkedAt: "2026-01-01T00:00:00Z",
  resultCode: "OK",
  summary: null,
  ...overrides,
});

describe("ownerGitHubAccessFormat", () => {
  it("maps check states to status copy", () => {
    expect(statusCopy(null, true).title).toBe("Checking access…");
    expect(statusCopy(baseCheck({ state: "CHECKING" }), false).tone).toBe("checking");
    expect(statusCopy(undefined, false)).toMatchObject({
      title: "Not checked.",
      tone: "muted",
    });
    expect(statusCopy(baseCheck({ state: "SUCCEEDED", summary: "  " }), false).detail).toContain(
      "GitHub accepted",
    );
    expect(statusCopy(baseCheck({ state: "SUCCESS", summary: "custom" }), false).detail).toBe(
      "custom",
    );
    expect(statusCopy(baseCheck({ state: "OK" }), false).tone).toBe("success");
    expect(statusCopy(baseCheck({ state: "TOKEN_REJECTED" }), false).title).toBe("Token rejected.");
    expect(statusCopy(baseCheck({ state: "REJECTED", summary: "bad" }), false).detail).toBe("bad");
    expect(statusCopy(baseCheck({ state: "PARTIAL_ACCESS" }), false).tone).toBe("warning");
    expect(statusCopy(baseCheck({ state: "RATE_LIMITED" }), false).title).toBe(
      "GitHub rate limit.",
    );
    expect(statusCopy(baseCheck({ state: "UNAVAILABLE" }), false).title).toContain("unavailable");
    expect(statusCopy(baseCheck({ state: "FAILED" }), false).tone).toBe("error");
    expect(statusCopy(baseCheck({ state: "NOT_CHECKED" }), false).detail).toContain(
      "Traffic access has not been checked yet",
    );
    expect(statusCopy(baseCheck({ state: "WEIRD", summary: null }), false)).toMatchObject({
      title: "Last check result.",
      detail: "WEIRD",
    });
  });

  it("formats expiry relative to now", () => {
    const now = Date.parse("2026-06-01T12:00:00Z");
    expect(formatExpires(null, now)).toBe("Not available");
    expect(formatExpires("not-a-date", now)).toBe("Not available");
    expect(formatExpires("2026-05-01T12:00:00Z", now)).toBe("Expired");
    expect(formatExpires("2026-06-01T12:30:00Z", now)).toBe("Today");
    expect(formatExpires("2026-06-02T12:00:00Z", now)).toBe("In 1 day");
    expect(formatExpires("2026-07-13T12:00:00Z", now)).toBe("In 42 days");
  });

  it("formats last-checked relative times", () => {
    const now = Date.parse("2026-06-01T12:00:00Z");
    expect(formatLastChecked(null, now)).toBe("Not checked");
    expect(formatLastChecked("bad", now)).toBe("Not checked");
    expect(formatLastChecked("2026-06-01T11:59:30Z", now)).toBe("Just now");
    expect(formatLastChecked("2026-06-01T11:59:00Z", now)).toBe("1 minute ago");
    expect(formatLastChecked("2026-06-01T11:50:00Z", now)).toBe("10 minutes ago");
    expect(formatLastChecked("2026-06-01T11:00:00Z", now)).toBe("1 hour ago");
    expect(formatLastChecked("2026-06-01T09:00:00Z", now)).toBe("3 hours ago");
    expect(formatLastChecked("2026-05-31T12:00:00Z", now)).toBe("1 day ago");
    expect(formatLastChecked("2026-05-30T12:00:00Z", now)).toBe("2 days ago");
    expect(formatLastChecked("2026-05-29T12:00:00Z", now)).toBe("3 days ago");
  });

  it("merges checks only for the current credential version", () => {
    expect(mergeCheckIntoConnection(null, baseCheck())).toBeNull();
    const prev: OwnerGitHubAccessConnection = {
      owner: { id: 1, login: "northstar" },
      configured: true,
      credential: {
        name: "primary",
        description: null,
        version: 2,
        expiresAt: null,
        lastCheck: null,
      },
    };
    expect(mergeCheckIntoConnection({ ...prev, credential: null }, baseCheck())).toEqual({
      ...prev,
      credential: null,
    });
    expect(
      mergeCheckIntoConnection(prev, baseCheck({ credentialVersion: 1, state: "SUCCEEDED" })),
    ).toBe(prev);
    const merged = mergeCheckIntoConnection(
      prev,
      baseCheck({ credentialVersion: 2, state: "SUCCEEDED", summary: "ok" }),
    );
    expect(merged?.credential?.lastCheck?.summary).toBe("ok");
  });
});
