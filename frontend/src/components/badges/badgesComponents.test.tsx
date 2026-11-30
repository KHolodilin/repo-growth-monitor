import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { BadgeEditor } from "./BadgeEditor";
import { BadgePreview } from "./BadgePreview";
import { BadgeTypeSelector } from "./BadgeTypeSelector";
import { EmbedCodePanel } from "./EmbedCodePanel";
import { ProfileKitOptions } from "./ProfileKitOptions";
import { defaultConfig } from "../../lib/badges/config";
import type { ProfileKitConfig } from "../../lib/badges/types";

const { copyText, getBadgeClicks } = vi.hoisted(() => ({
  copyText: vi.fn(),
  getBadgeClicks: vi.fn(),
}));

vi.mock("../../lib/badges/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../../lib/badges/api")>();
  return { ...actual, copyText, getBadgeClicks };
});

describe("badges components", () => {
  it("switches badge types", async () => {
    const user = userEvent.setup();
    const onChange = vi.fn();
    render(<BadgeTypeSelector value="PROFILE" onChange={onChange} />);
    const tabs = screen.getAllByRole("tab");
    expect(tabs[0]).toHaveAccessibleName("Profile kit");
    expect(screen.queryByRole("tab", { name: "View counter" })).not.toBeInTheDocument();
    expect(screen.getByRole("tab", { name: "Profile" })).toHaveAttribute("aria-selected", "true");
    await user.click(screen.getByRole("tab", { name: "Profile kit" }));
    expect(onChange).toHaveBeenCalledWith("PROFILE_KIT");
  });

  it("supports multi-metric compact selection", async () => {
    const user = userEvent.setup();
    let config = defaultConfig("PROFILE");
    if (config.type !== "PROFILE") {
      throw new Error("expected profile");
    }
    config = { ...config, format: "COMPACT", metrics: ["STARS"] };
    const onChange = vi.fn((next: typeof config) => {
      config = next;
    });
    const { rerender } = render(
      <BadgeEditor config={config} repositories={[]} onChange={onChange} />,
    );
    await user.click(screen.getByRole("button", { name: "Forks" }));
    expect(onChange).toHaveBeenCalled();
    const next = onChange.mock.calls.at(-1)?.[0];
    expect(next?.type).toBe("PROFILE");
    if (!next || next.type !== "PROFILE") {
      throw new Error("expected profile config");
    }
    expect(next.metrics).toContain("STARS");
    expect(next.metrics).toContain("FORKS");
    rerender(<BadgeEditor config={next} repositories={[]} onChange={onChange} />);
    expect(screen.getByText(/Compact badge will show 2 metrics/)).toBeInTheDocument();
  });

  it("toggles kit blocks independently", async () => {
    const user = userEvent.setup();
    const config = defaultConfig("PROFILE_KIT") as ProfileKitConfig;
    const onBlocks = vi.fn();
    const onCompactMetrics = vi.fn();
    const onTrafficMetrics = vi.fn();
    render(
      <ProfileKitOptions
        blocks={config.blocks}
        compactMetrics={["STARS"]}
        trafficMetrics={["VIEWS"]}
        topCount={config.topCount}
        growthMode={config.growthMode}
        onBlocks={onBlocks}
        onCompactMetrics={onCompactMetrics}
        onTrafficMetrics={onTrafficMetrics}
        onTopCount={vi.fn()}
        onGrowthMode={vi.fn()}
      />,
    );
    await user.click(screen.getByLabelText("Portfolio growth chart"));
    expect(onBlocks).toHaveBeenCalledWith(expect.objectContaining({ portfolioGrowth: false }));
    expect(screen.getByLabelText("Owner traffic")).toBeChecked();
    await user.click(screen.getByRole("button", { name: "Stars" }));
    expect(onCompactMetrics).not.toHaveBeenCalled();
    await user.click(screen.getByRole("button", { name: "Forks" }));
    expect(onCompactMetrics).toHaveBeenCalledWith(["STARS", "FORKS"]);
    await user.click(screen.getByRole("button", { name: "Views" }));
    expect(onTrafficMetrics).not.toHaveBeenCalled();
    await user.click(screen.getByRole("button", { name: "Visitors" }));
    expect(onTrafficMetrics).toHaveBeenCalledWith(["VIEWS", "VISITORS"]);
  });

  it("copies embed markdown", async () => {
    const user = userEvent.setup();
    copyText.mockResolvedValue(true);
    render(<EmbedCodePanel markdown={"![badge](https://example/x.svg)"} />);
    await user.click(screen.getByRole("button", { name: "Copy README markdown" }));
    await waitFor(() => expect(copyText).toHaveBeenCalledWith("![badge](https://example/x.svg)"));
    expect(await screen.findByRole("button", { name: "Copy README markdown" })).toHaveTextContent(
      "Copied",
    );
    cleanup();

    copyText.mockResolvedValue(false);
    render(<EmbedCodePanel markdown={"x"} />);
    await user.click(screen.getByRole("button", { name: "Copy README markdown" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Could not copy");
  });

  it("shows empty and error preview states", () => {
    const { rerender } = render(
      <BadgePreview status="empty" svg={null} message="Configure a badge to see a preview." />,
    );
    expect(screen.getByText(/Configure a badge/)).toBeInTheDocument();
    rerender(<BadgePreview status="error" svg={null} message="Preview failed" />);
    expect(screen.getByRole("alert")).toHaveTextContent("Preview failed");
    rerender(<BadgePreview status="forbidden" svg={null} message="Admin role required" />);
    expect(screen.getByRole("alert")).toHaveTextContent("Admin role required");
  });

  it("scales SVG preview to the container without horizontal overflow chrome", () => {
    const { container } = render(
      <BadgePreview
        status="ready"
        svg={'<svg width="720" height="200" viewBox="0 0 720 200"><text>wide</text></svg>'}
        message={null}
      />,
    );
    const frame = container.querySelector("section[aria-label='Badge preview'] > div");
    expect(frame?.className).toMatch(/max-w-full/);
    expect(frame?.className).toMatch(/overflow-hidden/);
    expect(frame?.className).toMatch(/\[&_svg\]:max-w-full/);
    expect(frame?.className).not.toMatch(/overflow-x-auto/);
  });

  it("keeps Top repos HTML preview wide enough for two columns", () => {
    render(
      <BadgePreview
        status="ready"
        contentType="text/html"
        svg={'<style>.rgm-top{}</style><div data-rgm-top-repos="1">top</div>'}
        message={null}
      />,
    );
    const iframe = screen.getByTitle("Top repositories widget preview");
    expect(iframe).toHaveStyle({ minWidth: "680px" });
    expect(iframe.parentElement?.className).toMatch(/overflow-x-auto/);
    expect(iframe.getAttribute("srcdoc") ?? "").toContain('<base href="about:blank">');
    expect(iframe.getAttribute("srcdoc") ?? "").toContain('data-rgm-top-repos="1"');
  });
});
