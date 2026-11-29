import { useState } from "react";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { defaultConfig } from "../../lib/badges/config";
import type { BadgeConfig } from "../../lib/badges/types";
import { BadgeEditor } from "./BadgeEditor";

const repos = [
  { id: 1, name: "one", fullName: "A/one" },
  { id: 2, name: "two", fullName: "A/two" },
];

function EditorHarness({ initial }: { initial: BadgeConfig }) {
  const [config, setConfig] = useState(initial);
  return (
    <div>
      <button type="button" onClick={() => setConfig(defaultConfig("REPOSITORY", 1))}>
        Use repository
      </button>
      <button type="button" onClick={() => setConfig(defaultConfig("PORTFOLIO_GROWTH"))}>
        Use growth
      </button>
      <button type="button" onClick={() => setConfig(defaultConfig("TOP_REPOSITORIES"))}>
        Use top
      </button>
      <button
        type="button"
        onClick={() => {
          const top = defaultConfig("TOP_REPOSITORIES");
          if (top.type !== "TOP_REPOSITORIES") {
            return;
          }
          setConfig({ ...top, selection: "MANUAL", repositoryIds: [1] });
        }}
      >
        Use top manual
      </button>
      <button type="button" onClick={() => setConfig(defaultConfig("PROFILE_KIT"))}>
        Use kit
      </button>
      <button type="button" onClick={() => setConfig(defaultConfig("VIEW_COUNTER"))}>
        Use counter
      </button>
      <BadgeEditor config={config} repositories={repos} onChange={setConfig} />
    </div>
  );
}

describe("BadgeEditor", () => {
  it("edits profile, repository, growth, top, kit, and counter configs", async () => {
    const user = userEvent.setup();
    render(<EditorHarness initial={defaultConfig("PROFILE")} />);

    await user.click(screen.getByRole("button", { name: "Dark" }));
    await user.click(screen.getByRole("button", { name: "90d" }));
    await user.click(screen.getByRole("button", { name: "Statistics card" }));
    expect(screen.getByLabelText("Mini charts")).toBeInTheDocument();
    await user.click(screen.getByLabelText("Show change"));
    await user.click(screen.getByLabelText("Mini charts"));
    await user.click(screen.getByLabelText("Include Profile views"));
    await user.click(screen.getByRole("button", { name: "Watchers" }));

    await user.click(screen.getByRole("button", { name: "Use repository" }));
    await user.selectOptions(screen.getByLabelText("Repository"), "2");

    await user.click(screen.getByRole("button", { name: "Use growth" }));
    await user.click(screen.getByRole("button", { name: "Stars gained per day" }));

    await user.click(screen.getByRole("button", { name: "Use top" }));
    await user.click(screen.getByRole("button", { name: "Top 4" }));
    await user.selectOptions(screen.getByLabelText("Ranking"), "VIEWS");
    await user.click(screen.getByRole("button", { name: "Use top manual" }));
    await user.click(screen.getByLabelText("Include two"));
    await user.click(screen.getByRole("button", { name: "Move one down" }));
    await user.click(screen.getByRole("button", { name: "Move two up" }));
    await user.click(screen.getByLabelText("Description"));
    await user.click(screen.getByLabelText("Language"));
    await user.click(screen.getByLabelText("Exclude archived"));
    await user.click(screen.getByLabelText("Exclude forks"));
    await user.click(screen.getByLabelText("Mini charts"));
    await user.click(screen.getByRole("button", { name: "Text + images" }));

    await user.click(screen.getByRole("button", { name: "Use kit" }));
    await user.click(screen.getByRole("button", { name: "Forks" }));
    await user.click(screen.getByRole("button", { name: "Visitors" }));
    await user.click(screen.getByRole("button", { name: "Gained per day" }));
    await user.click(screen.getByRole("button", { name: "Top 10" }));
    await user.click(screen.getByLabelText("Top repositories"));

    await user.click(screen.getByRole("button", { name: "Use counter" }));
    expect(screen.getByText(/View counter tracks profile image loads/)).toBeInTheDocument();
  });
});
