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
  const [nameTouched, setNameTouched] = useState(false);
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
      <BadgeEditor
        config={config}
        repositories={repos}
        nameTouched={nameTouched}
        onChange={setConfig}
        onNameTouched={() => setNameTouched(true)}
      />
    </div>
  );
}

describe("BadgeEditor", () => {
  it("edits profile, repository, growth, top, kit, and counter configs", async () => {
    const user = userEvent.setup();
    render(<EditorHarness initial={defaultConfig("PROFILE")} />);

    expect(screen.getByLabelText("Name")).toHaveValue("Profile statistics");
    await user.click(screen.getByRole("button", { name: "Statistics card" }));
    expect(screen.getByRole("switch", { name: "Mini charts" })).toBeInTheDocument();
    await user.click(screen.getByRole("switch", { name: "Show change" }));
    await user.click(screen.getByRole("switch", { name: "Mini charts" }));
    await user.click(screen.getByRole("button", { name: "Watchers" }));
    await user.click(screen.getByRole("switch", { name: "Show owner" }));

    await user.click(screen.getByRole("button", { name: "Use repository" }));
    await user.selectOptions(screen.getByLabelText("Repository"), "2");

    await user.click(screen.getByRole("button", { name: "Use growth" }));
    await user.click(screen.getByRole("button", { name: "Gained per day" }));
    expect(screen.getByText("All publishable tracked repositories")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Use top" }));
    await user.click(screen.getByRole("button", { name: "5" }));
    await user.click(screen.getByRole("button", { name: "Visitors" }));
    await user.click(screen.getByRole("button", { name: "Use top manual" }));
    expect(screen.getByRole("button", { name: "Choose repositories" })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
    await user.click(screen.getByLabelText("Include two"));
    await user.click(screen.getByRole("button", { name: "Move one down" }));
    await user.click(screen.getByRole("switch", { name: "Show portfolio total" }));
    await user.click(screen.getByRole("switch", { name: "Exclude archived" }));

    await user.click(screen.getByRole("button", { name: "Use kit" }));
    await user.click(screen.getByRole("button", { name: "Forks" }));
    await user.click(screen.getByRole("button", { name: "Visitors" }));
    await user.click(screen.getByRole("button", { name: "Gained per day" }));
    await user.click(screen.getByRole("button", { name: "10" }));
    await user.click(screen.getByLabelText("Top repositories"));

    await user.click(screen.getByRole("button", { name: "Use counter" }));
    expect(screen.getByText(/View counter tracks profile image loads/)).toBeInTheDocument();
  });
});
