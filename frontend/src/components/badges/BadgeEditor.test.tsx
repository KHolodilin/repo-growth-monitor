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

function EditorHarness({
  initial,
  startNameTouched = false,
}: {
  initial: BadgeConfig;
  startNameTouched?: boolean;
}) {
  const [config, setConfig] = useState(initial);
  const [nameTouched, setNameTouched] = useState(startNameTouched);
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
    await user.click(screen.getByRole("button", { name: "Star gains" }));
    expect(screen.getByText(/All publishable tracked repositories/)).toBeInTheDocument();
    expect(screen.getByText("Daily")).toBeInTheDocument();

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
    await user.click(screen.getByRole("button", { name: "Star gains" }));
    await user.click(screen.getByRole("button", { name: "10" }));
    await user.click(screen.getByLabelText("Top repositories"));

    await user.click(screen.getByRole("button", { name: "Use counter" }));
    expect(screen.getByText(/View counter tracks profile image loads/)).toBeInTheDocument();
  });

  it("validates badge name, period captions, ranking labels, and metric limits", async () => {
    const user = userEvent.setup();
    render(<EditorHarness initial={defaultConfig("PROFILE")} />);
    await user.click(screen.getByRole("button", { name: "Compact badge" }));
    await user.click(screen.getByRole("button", { name: "Stars" }));
    await user.click(screen.getByRole("button", { name: "Forks" }));
    await user.click(screen.getByRole("button", { name: "Watchers" }));
    await user.click(screen.getByRole("button", { name: "Contributors" }));
    expect(screen.getByText(/Selected 3 of 3/)).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Use top" }));
    expect(screen.getByText(/Stars show the current total/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Visitors" }));
    expect(screen.getByLabelText("Name")).toHaveValue("Top repositories by visitors");
    await user.click(screen.getByRole("switch", { name: "Show owner" }));
    await user.click(screen.getByRole("switch", { name: "Show comparison bars" }));
    await user.click(screen.getByRole("switch", { name: "Show portfolio total" }));

    await user.click(screen.getByRole("button", { name: "Use top manual" }));
    await user.click(screen.getByLabelText("Include two"));
    await user.click(screen.getByLabelText("Include two"));
    await user.click(screen.getByRole("button", { name: "Automatic ranking" }));
    await user.click(screen.getByRole("switch", { name: "Exclude forks" }));

    await user.click(screen.getByRole("button", { name: "Use kit" }));
    await user.click(screen.getByRole("button", { name: "Wrap automatically" }));
    await user.click(screen.getByRole("switch", { name: "Show owner" }));

    await user.click(screen.getByRole("button", { name: "Use growth" }));
    await user.click(screen.getByRole("button", { name: "7d" }));
    await user.click(screen.getByRole("button", { name: "Use repository" }));
    await user.clear(screen.getByLabelText("Name"));
    expect(screen.getByRole("alert")).toHaveTextContent(/Enter a name/);
  });

  it("keeps a custom top name after ranking changes when the name was edited", async () => {
    const user = userEvent.setup();
    render(<EditorHarness initial={defaultConfig("TOP_REPOSITORIES")} startNameTouched />);
    await user.clear(screen.getByLabelText("Name"));
    await user.type(screen.getByLabelText("Name"), "Custom top title");
    await user.click(screen.getByRole("button", { name: "Forks" }));
    expect(screen.getByLabelText("Name")).toHaveValue("Custom top title");
  });

  it("surfaces legacy Profile views, enforces Profile cap, and toggles repository metrics", async () => {
    const user = userEvent.setup();
    const base = defaultConfig("PROFILE");
    if (base.type !== "PROFILE") {
      throw new Error("expected PROFILE");
    }
    const legacyProfile: BadgeConfig = {
      ...base,
      metrics: ["STARS", "FORKS"],
      includeProfileViews: true,
    };
    render(<EditorHarness initial={legacyProfile} />);
    expect(screen.getByRole("button", { name: "Profile views" })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
    await user.click(screen.getByRole("button", { name: "Profile views" }));
    expect(screen.getByRole("button", { name: "Profile views" })).toHaveAttribute(
      "aria-pressed",
      "false",
    );

    await user.click(screen.getByRole("button", { name: "Compact badge" }));
    expect(screen.getByText(/Selected 2 of 3/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Watchers" }));
    expect(screen.getByText(/Selected 3 of 3/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Repositories" })).toBeDisabled();
    await user.click(screen.getByRole("button", { name: "Repositories" }));
    expect(screen.getByText(/Selected 3 of 3/)).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Use repository" }));
    await user.click(screen.getByRole("button", { name: "Watchers" }));
    expect(screen.getByRole("button", { name: "Watchers" })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
  });
});
