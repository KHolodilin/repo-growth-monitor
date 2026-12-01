import { describe, expect, it, vi } from "vitest";
import { ApiError } from "../api";
import { applyIfCurrent, idlePreview, loadPreview, loadingPreview } from "./preview";
import { defaultConfig } from "./config";

const { previewBadge } = vi.hoisted(() => ({
  previewBadge: vi.fn(),
}));

vi.mock("./api", () => ({
  previewBadge,
}));

function markup(svg: string, contentType = "image/svg+xml") {
  return { markup: svg, contentType };
}

describe("badges preview race", () => {
  it("starts idle and loading states", () => {
    expect(idlePreview()).toEqual({
      status: "empty",
      svg: null,
      contentType: null,
      message: null,
    });
    expect(loadingPreview()).toEqual({
      status: "loading",
      svg: null,
      contentType: null,
      message: null,
    });
    expect(
      loadingPreview({
        status: "ready",
        svg: "<svg/>",
        contentType: "image/svg+xml",
        message: null,
      }),
    ).toEqual({
      status: "loading",
      svg: "<svg/>",
      contentType: "image/svg+xml",
      message: null,
    });
  });

  it("ignores stale generations and abort", async () => {
    const applied: { gen: number; status: string }[] = [];
    previewBadge.mockImplementation(
      () =>
        new Promise((resolve) => {
          window.setTimeout(() => resolve(markup('<svg data-status="partial"/>')), 20);
        }),
    );

    const controller = new AbortController();
    const slow = loadPreview(
      1,
      defaultConfig("PROFILE"),
      1,
      (gen, state) => {
        applied.push({ gen, status: state.status });
      },
      controller.signal,
    );
    controller.abort();
    await slow;
    expect(applied.some((item) => item.status === "partial" || item.status === "ready")).toBe(
      false,
    );

    previewBadge.mockResolvedValueOnce(markup("<svg>ok</svg>"));
    await loadPreview(1, defaultConfig("PROFILE"), 2, (gen, state) => {
      applied.push({ gen, status: state.status });
    });
    expect(applied.some((item) => item.gen === 2 && item.status === "ready")).toBe(true);

    const states: string[] = [];
    applyIfCurrent(
      3,
      2,
      { status: "ready", svg: "x", contentType: "image/svg+xml", message: null },
      () => states.push("stale"),
    );
    applyIfCurrent(
      3,
      3,
      { status: "ready", svg: "x", contentType: "image/svg+xml", message: null },
      () => states.push("ok"),
    );
    expect(states).toEqual(["ok"]);
  });

  it("maps empty, forbidden, and error responses", async () => {
    const states: string[] = [];
    previewBadge.mockResolvedValueOnce(markup("   "));
    await loadPreview(1, defaultConfig("PROFILE"), 1, (_g, state) => states.push(state.status));
    expect(states.at(-1)).toBe("empty");

    previewBadge.mockRejectedValueOnce(new ApiError(403, "nope"));
    await loadPreview(1, defaultConfig("PROFILE"), 2, (_g, state) => states.push(state.status));
    expect(states.at(-1)).toBe("forbidden");

    previewBadge.mockRejectedValueOnce(new Error("boom"));
    await loadPreview(1, defaultConfig("PROFILE"), 3, (_g, state) => states.push(state.status));
    expect(states.at(-1)).toBe("error");

    previewBadge.mockRejectedValueOnce(new DOMException("Aborted", "AbortError"));
    const before = states.length;
    await loadPreview(1, defaultConfig("PROFILE"), 4, (_g, state) => states.push(state.status));
    expect(states.length).toBe(before + 1); // loading only
    expect(states.at(-1)).toBe("loading");

    previewBadge.mockResolvedValueOnce(markup('<svg data-partial="1"/>'));
    await loadPreview(1, defaultConfig("PROFILE"), 5, (_g, state) => states.push(state.status));
    expect(states.at(-1)).toBe("partial");

    previewBadge.mockRejectedValueOnce(new ApiError(403, ""));
    await loadPreview(1, defaultConfig("PROFILE"), 6, (_g, state) => {
      states.push(state.status);
      if (state.status === "forbidden") {
        expect(state.message).toBe("Admin role required");
      }
    });
    expect(states.at(-1)).toBe("forbidden");

    previewBadge.mockRejectedValueOnce(new ApiError(401, ""));
    await loadPreview(1, defaultConfig("PROFILE"), 7, (_g, state) => {
      states.push(state.status);
      if (state.status === "forbidden") {
        expect(state.message).toBe("Sign in required to preview badges.");
      }
    });
    expect(states.at(-1)).toBe("forbidden");

    previewBadge.mockRejectedValueOnce(new ApiError(401, "session expired"));
    await loadPreview(1, defaultConfig("PROFILE"), 8, (_g, state) => {
      states.push(state.status);
      if (state.status === "forbidden") {
        expect(state.message).toBe("session expired");
      }
    });
    expect(states.at(-1)).toBe("forbidden");

    previewBadge.mockRejectedValueOnce("string-error");
    await loadPreview(1, defaultConfig("PROFILE"), 9, (_g, state) => states.push(state.status));
    expect(states.at(-1)).toBe("error");
  });

  it("composes profile kit preview from enabled child badge previews", async () => {
    previewBadge
      .mockResolvedValueOnce(markup("<svg>compact</svg>"))
      .mockResolvedValueOnce(markup("<svg>traffic</svg>"))
      .mockResolvedValueOnce(markup('<svg data-status="partial">growth</svg>'))
      .mockResolvedValueOnce(markup("<svg>top-a6</svg>"));

    const states: { status: string; svg: string | null; contentType: string | null }[] = [];
    await loadPreview(1, defaultConfig("PROFILE_KIT"), 1, (_g, state) => {
      states.push({ status: state.status, svg: state.svg, contentType: state.contentType });
    });
    expect(previewBadge).toHaveBeenCalledTimes(4);
    expect(
      previewBadge.mock.calls.map((call) => {
        const body = call[1] as { type: string };
        return body.type;
      }),
    ).toEqual(["PROFILE", "PROFILE", "PORTFOLIO_GROWTH", "TOP_REPOSITORIES"]);
    const ready = states.at(-1);
    expect(ready?.status).toBe("partial");
    expect(ready?.contentType).toBe("image/svg+xml");
    expect(ready?.svg).toContain("<svg>compact</svg>");
    expect(ready?.svg).toContain("<svg>top-a6</svg>");

    previewBadge.mockClear();
    const emptyStates: string[] = [];
    await loadPreview(
      1,
      {
        ...defaultConfig("PROFILE_KIT"),
        blocks: {
          compactProfile: false,
          repositoryTraffic: false,
          portfolioGrowth: false,
          topRepositories: false,
        },
      } as ReturnType<typeof defaultConfig>,
      2,
      (_g, state) => emptyStates.push(state.status),
    );
    expect(previewBadge).not.toHaveBeenCalled();
    expect(emptyStates.at(-1)).toBe("empty");

    previewBadge
      .mockResolvedValueOnce(markup("<svg>a</svg>"))
      .mockResolvedValueOnce(markup("<svg>b</svg>"));
    const svgOnly: string[] = [];
    await loadPreview(
      1,
      {
        ...defaultConfig("PROFILE_KIT"),
        blocks: {
          compactProfile: true,
          repositoryTraffic: true,
          portfolioGrowth: false,
          topRepositories: false,
        },
      } as ReturnType<typeof defaultConfig>,
      3,
      (_g, state) => svgOnly.push(state.status),
    );
    expect(svgOnly.at(-1)).toBe("ready");
  });

  it("wraps mixed SVG+HTML kit children for iframe preview", async () => {
    previewBadge
      .mockResolvedValueOnce(markup("<svg>compact</svg>"))
      .mockResolvedValueOnce(
        markup('<div data-rgm-top="1">top-html</div>', "text/html;charset=utf-8"),
      )
      .mockResolvedValueOnce(markup("   "));

    const states: { status: string; svg: string | null; contentType: string | null }[] = [];
    await loadPreview(
      1,
      {
        ...defaultConfig("PROFILE_KIT"),
        blocks: {
          compactProfile: true,
          repositoryTraffic: false,
          portfolioGrowth: false,
          topRepositories: true,
        },
      } as ReturnType<typeof defaultConfig>,
      1,
      (_g, state) => {
        states.push({ status: state.status, svg: state.svg, contentType: state.contentType });
      },
    );
    const ready = states.at(-1);
    expect(ready?.status).toBe("ready");
    expect(ready?.contentType).toBe("text/html");
    expect(ready?.svg).toContain("<!DOCTYPE html>");
    expect(ready?.svg).toContain('class="rgm-kit-svg"');
    expect(ready?.svg).toContain("<svg>compact</svg>");
    expect(ready?.svg).toContain('data-rgm-top="1"');
  });

  it("joins an empty kit when every child preview is blank", async () => {
    previewBadge.mockResolvedValueOnce(markup("  ")).mockResolvedValueOnce(markup("\n"));
    const states: { status: string; message: string | null }[] = [];
    await loadPreview(
      1,
      {
        ...defaultConfig("PROFILE_KIT"),
        blocks: {
          compactProfile: true,
          repositoryTraffic: true,
          portfolioGrowth: false,
          topRepositories: false,
        },
      } as ReturnType<typeof defaultConfig>,
      1,
      (_g, state) => states.push({ status: state.status, message: state.message }),
    );
    expect(states.at(-1)?.status).toBe("empty");
    expect(states.at(-1)?.message).toBe("Enable at least one kit block to preview.");
  });

  it("returns empty kit markup when aborted between child previews", async () => {
    const controller = new AbortController();
    previewBadge.mockImplementationOnce(() => {
      controller.abort();
      return Promise.resolve(markup("<svg>compact</svg>"));
    });

    const states: string[] = [];
    await loadPreview(
      1,
      {
        ...defaultConfig("PROFILE_KIT"),
        blocks: {
          compactProfile: true,
          repositoryTraffic: true,
          portfolioGrowth: false,
          topRepositories: false,
        },
      } as ReturnType<typeof defaultConfig>,
      1,
      (_g, state) => states.push(state.status),
      controller.signal,
    );
    expect(states.at(-1)).toBe("loading");
  });
});
