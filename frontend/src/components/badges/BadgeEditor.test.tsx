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

function visibleFieldOrder(): string[] {
  const root = document.body;
  const nodes = root.querySelectorAll(
    "label[for='badge-name'], label.flex.items-center, p.text-sm.font-medium, label[for='badge-repository'], select#badge-repository",
  );
  const labels: string[] = [];
  for (const node of nodes) {
    if (node instanceof HTMLSelectElement) {
      continue;
    }
    const text = (node.textContent ?? "").replace(/\s+/g, " ").trim();
    if (!text || labels[labels.length - 1] === text) {
      continue;
    }
    labels.push(text);
  }
  return labels;
}

describe("BadgeEditor", () => {
  it("orders profile constructor fields top-to-bottom", () => {
    render(<EditorHarness initial={defaultConfig("PROFILE")} />);
    expect(visibleFieldOrder()).toEqual([
      "Name",
      "Display",
      "Period",
      "Theme",
      "Metrics",
      "Show change",
      "Mini charts",
      "Show owner",
    ]);
  });

  it("orders repository constructor fields with repository after name", () => {
    render(<EditorHarness initial={defaultConfig("REPOSITORY", 1)} />);
    expect(visibleFieldOrder()[0]).toBe("Name");
    expect(visibleFieldOrder()).toContain("Repository");
    expect(visibleFieldOrder().indexOf("Repository")).toBeLessThan(
      visibleFieldOrder().indexOf("Display"),
    );
    expect(visibleFieldOrder().indexOf("Display")).toBeLessThan(
      visibleFieldOrder().indexOf("Period"),
    );
    expect(visibleFieldOrder().indexOf("Period")).toBeLessThan(
      visibleFieldOrder().indexOf("Theme"),
    );
    expect(visibleFieldOrder().indexOf("Theme")).toBeLessThan(
      visibleFieldOrder().indexOf("Metrics"),
    );
    expect(visibleFieldOrder().indexOf("Metrics")).toBeLessThan(
      visibleFieldOrder().indexOf("Show change"),
    );
    expect(visibleFieldOrder().indexOf("Show owner")).toBe(
      visibleFieldOrder().length - 1,
    );
  });

  it("orders portfolio growth fields with chart mode before period and metric after theme", () => {
    render(<EditorHarness initial={defaultConfig("PORTFOLIO_GROWTH")} />);
    const order = visibleFieldOrder();
    expect(order).toEqual([
      "Name",
      "Chart mode",
      "Period",
      "Theme",
      "Metric",
      "Show owner",
    ]);
  });

  it("orders top repositories fields with toggles after repositories", () => {
    render(<EditorHarness initial={defaultConfig("TOP_REPOSITORIES")} />);
    const order = visibleFieldOrder();
    expect(order.indexOf("Name")).toBe(0);
    expect(order.indexOf("Period")).toBeLessThan(order.indexOf("Theme"));
    expect(order.indexOf("Theme")).toBeLessThan(order.indexOf("Metric"));
    expect(order.indexOf("Metric")).toBeLessThan(order.indexOf("Top count"));
    expect(order.indexOf("Top count")).toBeLessThan(order.indexOf("Repositories"));
    expect(order.indexOf("Repositories")).toBeLessThan(order.indexOf("Show portfolio total"));
    expect(order.indexOf("Show portfolio total")).toBeLessThan(
      order.indexOf("Show comparison bars"),
    );
    expect(order.indexOf("Show comparison bars")).toBeLessThan(order.indexOf("Exclude archived"));
    expect(order.indexOf("Exclude archived")).toBeLessThan(order.indexOf("Exclude forks"));
    expect(order.indexOf("Exclude forks")).toBeLessThan(order.indexOf("Show owner"));
  });

  it("edits profile, repository, growth, top, and counter configs", async () => {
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
    expect(screen.getByText("Metric")).toBeInTheDocument();
    expect(screen.getByText("Chart mode")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Unique cloners" }));
    expect(screen.getByLabelText("Name")).toHaveValue("Portfolio unique cloners history");
    await user.click(screen.getByRole("button", { name: "Star gains" }));
    expect(
      screen.queryByText(/All publishable tracked repositories · Unique cloners/),
    ).not.toBeInTheDocument();
    expect(screen.queryByText("Daily")).not.toBeInTheDocument();
    expect(screen.getByRole("switch", { name: "Show owner" })).toBeInTheDocument();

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

    await user.click(screen.getByRole("button", { name: "Use counter" }));
    expect(screen.getByLabelText("Name")).toBeInTheDocument();
    expect(screen.queryByText(/View counter tracks profile image loads/)).not.toBeInTheDocument();
  });

  it("validates badge name, ranking labels, and metric limits", async () => {
    const user = userEvent.setup();
    render(<EditorHarness initial={defaultConfig("PROFILE")} />);
    await user.click(screen.getByRole("button", { name: "Compact badge" }));
    await user.click(screen.getByRole("button", { name: "Stars" }));
    await user.click(screen.getByRole("button", { name: "Forks" }));
    await user.click(screen.getByRole("button", { name: "Watchers" }));
    await user.click(screen.getByRole("button", { name: "Contributors" }));
    expect(screen.getByText(/Selected 3 of 3/)).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Use top" }));
    expect(screen.queryByText(/Stars show the current total/)).not.toBeInTheDocument();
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
