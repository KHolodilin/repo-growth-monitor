import { describe, expect, it, vi } from "vitest";
import { defaultConfig } from "./config";
import {
  copyText,
  createBadge,
  createBadgeKit,
  deleteBadge,
  deleteBadgeKit,
  getBadge,
  getBadgeClicks,
  getBadgeEmbedCode,
  getBadgeKit,
  getBadgeKitClicks,
  getBadgeKitEmbedCode,
  listOwnerBadges,
  previewBadge,
  toClickStatsResponse,
  updateBadge,
  updateBadgeKit,
  updateBadgePublication,
} from "./api";

const { api } = vi.hoisted(() => ({
  api: vi.fn(),
}));

vi.mock("../api", () => ({
  api,
  ApiError: class ApiError extends Error {
    status: number;
    constructor(status: number, message: string) {
      super(message);
      this.status = status;
    }
  },
}));

describe("badges api client", () => {
  it("calls management endpoints", async () => {
    api.mockResolvedValue({ items: [], nextCursor: null });
    await listOwnerBadges(7);
    api.mockResolvedValueOnce({ items: null, nextCursor: "next" });
    await expect(listOwnerBadges(7)).resolves.toEqual({ items: [], nextCursor: "next" });
    expect(api).toHaveBeenCalledWith("/api/v1/admin/owners/7/badges");
    api.mockResolvedValueOnce([{ id: 1 }]);
    await expect(listOwnerBadges(7)).resolves.toEqual({ items: [{ id: 1 }], nextCursor: null });

    api.mockResolvedValue({ id: 1 });
    await createBadge(7, { config: defaultConfig("PROFILE") as never }, "key-1");
    expect(api).toHaveBeenCalledWith(
      "/api/v1/admin/owners/7/badges",
      expect.objectContaining({
        method: "POST",
        headers: { "Idempotency-Key": "key-1" },
      }),
    );
    await createBadge(7, { config: defaultConfig("PROFILE") as never });
    expect(api).toHaveBeenCalledWith(
      "/api/v1/admin/owners/7/badges",
      expect.objectContaining({ method: "POST", headers: {} }),
    );

    await getBadge(3);
    expect(api).toHaveBeenCalledWith("/api/v1/admin/badges/3");

    await updateBadge(3, { config: defaultConfig("PROFILE") as never, version: 1 });
    expect(api).toHaveBeenCalledWith(
      "/api/v1/admin/badges/3",
      expect.objectContaining({ method: "PUT" }),
    );

    api.mockResolvedValue({ svg: "<svg/>", contentType: "image/svg+xml" });
    await expect(previewBadge(7, defaultConfig("PROFILE"))).resolves.toEqual({
      markup: "<svg/>",
      contentType: "image/svg+xml",
    });
    expect(api).toHaveBeenCalledWith(
      "/api/v1/admin/owners/7/badge-previews",
      expect.objectContaining({
        method: "POST",
      }),
    );
    const previewCall = api.mock.calls.find(
      (call: unknown[]) => typeof call[0] === "string" && call[0].includes("badge-previews"),
    );
    expect(JSON.parse(String((previewCall?.[1] as { body?: string })?.body ?? "{}"))).toMatchObject(
      {
        type: "PROFILE",
        theme: "DARK",
        period: "30d",
        format: "STATISTICS_CARD",
      },
    );
    expect(
      JSON.parse(String((previewCall?.[1] as { body?: string })?.body ?? "{}")),
    ).not.toHaveProperty("config");

    api.mockResolvedValueOnce({});
    await expect(previewBadge(7, defaultConfig("PROFILE"))).resolves.toEqual({
      markup: "",
      contentType: "image/svg+xml",
    });
    await expect(previewBadge(7, defaultConfig("PROFILE_KIT"))).rejects.toThrow(
      /not available for profile kits/i,
    );

    await getBadgeEmbedCode(3);
    expect(api).toHaveBeenCalledWith("/api/v1/admin/badges/3/embed-code");

    await createBadgeKit(7, { config: defaultConfig("PROFILE_KIT") as never }, "kit-1");
    expect(api).toHaveBeenCalledWith(
      "/api/v1/admin/owners/7/badge-kits",
      expect.objectContaining({ method: "POST" }),
    );
    await createBadgeKit(7, { config: defaultConfig("PROFILE_KIT") as never });
    expect(api).toHaveBeenCalledWith(
      "/api/v1/admin/owners/7/badge-kits",
      expect.objectContaining({ method: "POST", headers: {} }),
    );

    await getBadgeKit(9);
    await updateBadgeKit(9, { config: defaultConfig("PROFILE_KIT") as never, version: 2 });
    await getBadgeKitEmbedCode(9);
    api.mockResolvedValue({
      period: "7d",
      periodClicks: 2,
      periodLoads: 5,
      totalClicks: 9,
      totalLoads: 11,
      daily: [{ date: "2026-01-01", clicks: 2, loads: 5 }],
    });
    await expect(getBadgeClicks(3, "7d")).resolves.toEqual({
      period: "7d",
      totalClicks: 2,
      totalLoads: 5,
      points: [{ date: "2026-01-01", clicks: 2, loads: 5 }],
      blocks: undefined,
    });
    api.mockResolvedValue({ period: "all", totalClicks: 0, totalLoads: 0, daily: [] });
    await getBadgeKitClicks(9, "all");
    await updateBadgePublication(3, { published: false });
    expect(api).toHaveBeenCalledWith(
      "/api/v1/admin/badges/3/publication",
      expect.objectContaining({ method: "PUT" }),
    );
    api.mockResolvedValue(undefined);
    await deleteBadge(3);
    await deleteBadgeKit(9);
    expect(api).toHaveBeenCalledWith("/api/v1/admin/badges/3", { method: "DELETE" });
    expect(api).toHaveBeenCalledWith("/api/v1/admin/badge-kits/9", { method: "DELETE" });
  });

  it("normalizes empty click stats wire payloads", () => {
    expect(toClickStatsResponse(undefined)).toEqual({
      period: "30d",
      totalClicks: 0,
      totalLoads: 0,
      points: [],
      blocks: undefined,
    });
    expect(
      toClickStatsResponse({ blocks: "not-an-array" as unknown as never }).blocks,
    ).toBeUndefined();
    expect(
      toClickStatsResponse({
        period: "30d",
        points: [{ date: "2026-01-02", clicks: 1, loads: 2 }],
        totalClicks: 1,
        totalLoads: 2,
      }),
    ).toMatchObject({
      points: [{ date: "2026-01-02", clicks: 1, loads: 2 }],
      totalClicks: 1,
    });
  });

  it("copies markdown via clipboard or fallback", async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.assign(navigator, { clipboard: { writeText } });
    await expect(copyText("hello")).resolves.toBe(true);
    expect(writeText).toHaveBeenCalledWith("hello");

    writeText.mockRejectedValueOnce(new Error("denied"));
    Object.defineProperty(document, "execCommand", {
      configurable: true,
      value: vi.fn(() => true),
    });
    await expect(copyText("fallback")).resolves.toBe(true);

    Object.assign(navigator, { clipboard: undefined });
    Object.defineProperty(document, "execCommand", {
      configurable: true,
      value: vi.fn(() => {
        throw new Error("no");
      }),
    });
    await expect(copyText("nope")).resolves.toBe(false);
  });
});
