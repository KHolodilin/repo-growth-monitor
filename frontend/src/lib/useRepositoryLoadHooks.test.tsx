/**
 * @vitest-environment jsdom
 */
import { act, cleanup, renderHook, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { useRepositoryCard } from "./useRepositoryCard";
import { useRepositorySearch } from "./useRepositorySearch";
import { useRepositoryTopics } from "./useRepositoryTopics";
import { useRepositoryTraffic } from "./useRepositoryTraffic";

const { api } = vi.hoisted(() => ({ api: vi.fn() }));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  api,
}));

afterEach(() => cleanup());
beforeEach(() => {
  api.mockReset();
  api.mockResolvedValue([]);
});

describe("repository detail load hooks", () => {
  it("skips card follow and reload when repository id is missing", async () => {
    const { result } = renderHook(() => useRepositoryCard(undefined));
    expect(result.current.loading).toBe(false);
    await act(async () => {
      await result.current.reload();
    });
    expect(api).not.toHaveBeenCalled();
  });

  it("skips traffic follow and reload when disabled", async () => {
    const { result } = renderHook(() => useRepositoryTraffic("13", "7d", false, false));
    expect(result.current.loading).toBe(false);
    await act(async () => {
      await result.current.reload();
    });
    expect(api).not.toHaveBeenCalled();
  });

  it("skips search and topics reload when disabled", async () => {
    const search = renderHook(() => useRepositorySearch("13", false));
    const topics = renderHook(() => useRepositoryTopics("13", false));
    expect(search.result.current.loading).toBe(false);
    expect(topics.result.current.loading).toBe(false);
    await act(async () => {
      await search.result.current.reload();
      await topics.result.current.reload();
    });
    expect(api).not.toHaveBeenCalled();
  });

  it("loads traffic after becoming enabled and surfaces transport errors", async () => {
    api.mockRejectedValue(new Error("traffic down"));
    const { result, rerender } = renderHook(
      ({ enabled }: { enabled: boolean }) => useRepositoryTraffic("13", "7d", false, enabled),
      { initialProps: { enabled: false } },
    );
    expect(result.current.loading).toBe(false);
    rerender({ enabled: true });
    await waitFor(() => expect(result.current.error).toBe("traffic down"));
    expect(result.current.loading).toBe(false);
  });
});
