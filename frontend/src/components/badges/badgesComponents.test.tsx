import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { BadgeEditor } from "./BadgeEditor";
import { BadgePreview } from "./BadgePreview";
import { BadgeTypeSelector } from "./BadgeTypeSelector";
import { EmbedCodePanel } from "./EmbedCodePanel";
import { ThemeSelector } from "./ThemeSelector";
import { defaultConfig } from "../../lib/badges/config";

const { copyText, getBadgeClicks } = vi.hoisted(() => ({
  copyText: vi.fn(),
  getBadgeClicks: vi.fn(),
}));

vi.mock("../../lib/badges/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../../lib/badges/api")>();
  return { ...actual, copyText, getBadgeClicks };
});

describe("badges components", () => {
  it("switches badge types with segmented tabs in constructor order", async () => {
    const user = userEvent.setup();
    const onChange = vi.fn();
    const { container } = render(
      <BadgeTypeSelector value="TOP_REPOSITORIES" onChange={onChange} />,
    );
    const tabs = screen.getAllByRole("tab");
    expect(tabs.map((tab) => tab.textContent)).toEqual([
      "Profile",
      "Portfolio growth",
      "Top repositories",
      "Repository",
      "Languages",
    ]);
    expect(container.firstElementChild).toHaveClass("bg-muted");
    expect(screen.queryByRole("tab", { name: "View counter" })).not.toBeInTheDocument();
    expect(screen.getByRole("tab", { name: "Top repositories" })).toHaveAttribute(
      "aria-selected",
      "true",
    );
    expect(screen.getByRole("tab", { name: "Top repositories" })).toHaveClass("bg-card");
    expect(screen.getByRole("tab", { name: "Profile" })).not.toHaveClass("bg-card");
    expect(screen.queryByRole("tab", { name: "Profile kit" })).not.toBeInTheDocument();
    await user.click(screen.getByRole("tab", { name: "Profile" }));
    expect(onChange).toHaveBeenCalledWith("PROFILE");
    await user.click(screen.getByRole("tab", { name: "Repository" }));
    expect(onChange).toHaveBeenCalledWith("REPOSITORY");
  });

  it("uses muted-track chips without per-option gray borders", async () => {
    const user = userEvent.setup();
    const onTheme = vi.fn();
    render(<ThemeSelector theme="LIGHT" onTheme={onTheme} />);
    const group = screen.getByRole("group", { name: "Badge theme" });
    expect(group).toHaveClass("bg-muted", "rounded-lg", "border", "w-fit", "self-start");
    const light = screen.getByRole("button", { name: "Light" });
    const dark = screen.getByRole("button", { name: "Dark" });
    expect(light).toHaveClass("bg-card", "shadow-xs");
    expect(light.className).not.toMatch(/rounded-full/);
    expect(light.className).not.toMatch(/border-primary/);
    expect(dark.className).not.toMatch(/\bborder\b/);
    expect(dark.className).not.toMatch(/border-border/);
    await user.click(dark);
    expect(onTheme).toHaveBeenCalledWith("DARK");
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
    expect(screen.queryByText("Repository stats:")).not.toBeInTheDocument();
    expect(screen.queryByText("Traffic:")).not.toBeInTheDocument();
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
