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
  it("switches badge types with underline tabs", async () => {
    const user = userEvent.setup();
    const onChange = vi.fn();
    render(<BadgeTypeSelector value="TOP_REPOSITORIES" onChange={onChange} />);
    expect(screen.getByRole("tab", { name: "Portfolio growth" })).toBeInTheDocument();
    expect(screen.queryByRole("tab", { name: "View counter" })).not.toBeInTheDocument();
    expect(screen.getByRole("tab", { name: "Top repositories" })).toHaveAttribute(
      "aria-selected",
      "true",
    );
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
      <BadgeEditor
        config={config}
        repositories={[]}
        nameTouched={false}
        onChange={onChange}
        onNameTouched={vi.fn()}
      />,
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
    rerender(
      <BadgeEditor
        config={next}
        repositories={[]}
        nameTouched={false}
        onChange={onChange}
        onNameTouched={vi.fn()}
      />,
    );
    expect(screen.getByText(/Selected 2 of 3/)).toBeInTheDocument();
    expect(screen.getByText("Repository stats:")).toBeInTheDocument();
    expect(screen.getByText("Traffic:")).toBeInTheDocument();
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
        layout={config.layout}
        showOwner={config.showOwner}
        onBlocks={onBlocks}
        onCompactMetrics={onCompactMetrics}
        onTrafficMetrics={onTrafficMetrics}
        onTopCount={vi.fn()}
        onGrowthMode={vi.fn()}
        onLayout={vi.fn()}
        onShowOwner={vi.fn()}
      />,
    );
    await user.click(screen.getByLabelText("Portfolio growth"));
    expect(onBlocks).toHaveBeenCalledWith(expect.objectContaining({ portfolioGrowth: false }));
    expect(screen.getByLabelText("Traffic")).toBeChecked();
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
  });

  it("shows live preview states without desktop/mobile toggle", () => {
    const { rerender } = render(<BadgePreview status="loading" svg={null} message={null} />);
    expect(screen.getByText("Live preview")).toBeInTheDocument();
    expect(screen.getByText("Actual size · 360 px")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Desktop" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Mobile" })).not.toBeInTheDocument();

    rerender(<BadgePreview status="ready" svg={"<svg><text>ok</text></svg>"} message={null} />);
    expect(screen.getByText("ok")).toBeInTheDocument();
    cleanup();
  });

  it("shows empty markdown placeholder until save", () => {
    render(<EmbedCodePanel markdown={null} />);
    expect(screen.getByText("Save your badge to generate Markdown.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Copy README markdown" })).toBeDisabled();
  });
});
