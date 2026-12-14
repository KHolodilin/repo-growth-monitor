import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { LanguagesOptions } from "./LanguagesOptions";

vi.mock("./TopCountSelector", () => ({
  TopCountSelector: ({ onCount }: { onCount: (count: number) => void }) => (
    <button type="button" onClick={() => onCount(4)}>
      legacy
    </button>
  ),
}));

describe("LanguagesOptions count gate", () => {
  it("does not forward a Top count outside 3 / 5 / 10", async () => {
    const user = userEvent.setup();
    const onCount = vi.fn();
    render(<LanguagesOptions count={5} showOwner onCount={onCount} onShowOwner={vi.fn()} />);
    await user.click(screen.getByRole("button", { name: "legacy" }));
    expect(onCount).not.toHaveBeenCalled();
  });
});
