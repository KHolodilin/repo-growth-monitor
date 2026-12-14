import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { defaultConfig } from "../../lib/badges/config";
import type { TopRepositoriesConfig } from "../../lib/badges/types";
import { LanguagesOptions } from "./LanguagesOptions";
import { TopCountSelector, isLegacyTopCount } from "./TopCountSelector";
import { TopRepositoriesOptions } from "./TopRepositoriesOptions";

function topOptions(count: TopRepositoriesConfig["count"], onCount = vi.fn()) {
  const top = defaultConfig("TOP_REPOSITORIES") as TopRepositoriesConfig;
  return (
    <TopRepositoriesOptions
      count={count}
      ranking={top.ranking}
      selection="AUTO"
      repositoryIds={[]}
      repositories={[]}
      excludeArchived
      excludeForks
      showPortfolioTotal
      showComparisonBars
      showOwner
      onCount={onCount}
      onRanking={vi.fn()}
      onSelection={vi.fn()}
      onRepositoryIds={vi.fn()}
      onExcludeArchived={vi.fn()}
      onExcludeForks={vi.fn()}
      onShowPortfolioTotal={vi.fn()}
      onShowComparisonBars={vi.fn()}
      onShowOwner={vi.fn()}
    />
  );
}

describe("TopCountSelector", () => {
  it("offers only 3 / 5 / 10 and marks the selected value", () => {
    render(<TopCountSelector count={5} onCount={vi.fn()} />);
    const group = screen.getByRole("group", { name: "Top count" });
    expect(group.querySelectorAll("button")).toHaveLength(3);
    expect(screen.getByRole("button", { name: "5" })).toHaveAttribute("aria-pressed", "true");
    expect(screen.getByRole("button", { name: "3" })).toHaveAttribute("aria-pressed", "false");
    expect(screen.queryByRole("button", { name: /Legacy/ })).not.toBeInTheDocument();
  });

  it("shows a legacy option only when allowed and currently selected", () => {
    const { rerender } = render(<TopCountSelector count={4} onCount={vi.fn()} allowLegacy />);
    expect(screen.getByRole("button", { name: "Legacy: Top 4" })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
    rerender(<TopCountSelector count={6} onCount={vi.fn()} allowLegacy />);
    expect(screen.getByRole("button", { name: "Legacy: Top 6" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Legacy: Top 4" })).not.toBeInTheDocument();
    rerender(<TopCountSelector count={3} onCount={vi.fn()} allowLegacy />);
    expect(screen.queryByRole("button", { name: /Legacy/ })).not.toBeInTheDocument();
    rerender(<TopCountSelector count={4} onCount={vi.fn()} />);
    expect(screen.queryByRole("button", { name: /Legacy/ })).not.toBeInTheDocument();
    expect(isLegacyTopCount(4)).toBe(true);
    expect(isLegacyTopCount(5)).toBe(false);
  });

  it("is the one Top count control used by Top repositories and Languages", async () => {
    const user = userEvent.setup();
    const onTop = vi.fn();
    const { unmount } = render(topOptions(6, onTop));
    expect(screen.getAllByRole("group", { name: "Top count" })).toHaveLength(1);
    expect(screen.getByRole("button", { name: "Legacy: Top 6" })).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "10" }));
    expect(onTop).toHaveBeenCalledWith(10);
    unmount();

    const onLanguages = vi.fn();
    render(<LanguagesOptions count={3} showOwner onCount={onLanguages} onShowOwner={vi.fn()} />);
    expect(screen.getAllByRole("group", { name: "Top count" })).toHaveLength(1);
    expect(screen.queryByRole("button", { name: /Legacy/ })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "5" }));
    expect(onLanguages).toHaveBeenCalledWith(5);
  });
});

describe("LanguagesOptions", () => {
  it("explains automatic ranking and toggles Show owner without other Top options", async () => {
    const user = userEvent.setup();
    const onShowOwner = vi.fn();
    render(<LanguagesOptions count={10} showOwner onCount={vi.fn()} onShowOwner={onShowOwner} />);
    expect(screen.getByText(/ranked automatically by code volume/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "10" })).toHaveAttribute("aria-pressed", "true");
    expect(screen.queryByText("Exclude forks")).not.toBeInTheDocument();
    expect(screen.queryByText("Choose repositories")).not.toBeInTheDocument();
    await user.click(screen.getByRole("switch", { name: "Show owner" }));
    expect(onShowOwner).toHaveBeenCalledWith(false);
  });

  it("forwards 3, 5 and 10 and ignores any other Top count", async () => {
    const user = userEvent.setup();
    const onCount = vi.fn();
    const { unmount } = render(
      <LanguagesOptions count={5} showOwner onCount={onCount} onShowOwner={vi.fn()} />,
    );
    await user.click(screen.getByRole("button", { name: "3" }));
    await user.click(screen.getByRole("button", { name: "5" }));
    await user.click(screen.getByRole("button", { name: "10" }));
    expect(onCount).toHaveBeenNthCalledWith(1, 3);
    expect(onCount).toHaveBeenNthCalledWith(2, 5);
    expect(onCount).toHaveBeenNthCalledWith(3, 10);
    unmount();
  });
});
