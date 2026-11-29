import { describe, expect, it, vi } from "vitest";
import { defaultConfig } from "./config";
import {
  copyText,
  createBadge,
  createBadgeKit,
  getBadge,
  getBadgeClicks,
  getBadgeEmbedCode,
  getBadgeKit,
  getBadgeKitClicks,
  getBadgeKitEmbedCode,
  listOwnerBadges,
  previewBadge,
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
    await expect(previewBadge(7, defaultConfig("PROFILE"))).resolves.toBe("<svg/>");
    expect(api).toHaveBeenCalledWith(
      "/api/v1/admin/owners/7/badge-previews",
      expect.objectContaining({
        method: "POST",
        body: expect.stringContaining('"type":"PROFILE"'),
      }),
    );
    const previewCall = api.mock.calls.find(
      (call: unknown[]) => typeof call[0] === "string" && call[0].includes("badge-previews"),
    );
    expect(JSON.parse(String((previewCall?.[1] as { body?: string })?.body ?? "{}"))).toMatchObject(
      {
        type: "PROFILE",
        theme: "LIGHT",
        period: "30d",
        format: "COMPACT",
      },
    );
    expect(
      JSON.parse(String((previewCall?.[1] as { body?: string })?.body ?? "{}")),
    ).not.toHaveProperty("config");

    api.mockResolvedValueOnce({});
    await expect(previewBadge(7, defaultConfig("PROFILE"))).resolves.toBe("");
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
    await getBadgeClicks(3, "7d");
    await getBadgeKitClicks(9, "all");
    await updateBadgePublication(3, { published: false });
    expect(api).toHaveBeenCalledWith(
      "/api/v1/admin/badges/3/publication",
      expect.objectContaining({ method: "PUT" }),
    );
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
