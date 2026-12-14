import { useState } from "react";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { defaultConfig } from "../../lib/badges/config";
import type { BadgeConfig } from "../../lib/badges/types";
import { BadgeEditor } from "./BadgeEditor";

function Harness({ onConfig }: { onConfig?: (config: BadgeConfig) => void }) {
  const [config, setConfig] = useState<BadgeConfig>(defaultConfig("MOST_USED_LANGUAGES"));
  return (
    <BadgeEditor
      config={config}
      repositories={[]}
      nameTouched={false}
      onChange={(next) => {
        setConfig(next);
        onConfig?.(next);
      }}
      onNameTouched={() => undefined}
    />
  );
}

describe("BadgeEditor for Most used languages", () => {
  it("shows Name, Theme, Top count, ranking note and Show owner only", () => {
    render(<Harness />);
    expect(screen.getByLabelText("Name")).toHaveValue("Most used languages");
    expect(screen.getByRole("group", { name: "Badge theme" })).toBeInTheDocument();
    expect(screen.getByRole("group", { name: "Top count" })).toBeInTheDocument();
    expect(screen.getByText(/ranked automatically/)).toBeInTheDocument();
    expect(screen.getByRole("switch", { name: "Show owner" })).toHaveAttribute(
      "aria-checked",
      "true",
    );

    expect(screen.queryByRole("group", { name: "Period" })).not.toBeInTheDocument();
    expect(screen.queryByText("Metric")).not.toBeInTheDocument();
    expect(screen.queryByRole("switch", { name: "Show change" })).not.toBeInTheDocument();
    expect(screen.queryByRole("switch", { name: "Mini charts" })).not.toBeInTheDocument();
    expect(screen.queryByRole("switch", { name: "Exclude forks" })).not.toBeInTheDocument();
    expect(screen.queryByRole("switch", { name: "Exclude archived" })).not.toBeInTheDocument();
    expect(screen.queryByRole("group", { name: "Repositories" })).not.toBeInTheDocument();
    expect(screen.getAllByRole("switch")).toHaveLength(1);
  });

  it("updates count and Show owner in the draft", async () => {
    const user = userEvent.setup();
    let latest: BadgeConfig | null = null;
    render(<Harness onConfig={(config) => (latest = config)} />);
    await user.click(screen.getByRole("button", { name: "10" }));
    expect(latest).toMatchObject({ type: "MOST_USED_LANGUAGES", count: 10 });
    await user.click(screen.getByRole("switch", { name: "Show owner" }));
    expect(latest).toMatchObject({ showOwner: false, count: 10 });
    expect(screen.queryByRole("button", { name: /Legacy/ })).not.toBeInTheDocument();
  });
});
