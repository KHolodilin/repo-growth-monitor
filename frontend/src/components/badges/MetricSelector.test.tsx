import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { PROFILE_METRICS } from "../../lib/badges/config";
import { MetricSelector } from "./MetricSelector";
import { ProfileMetricGroup } from "./ProfileMetricGroup";
import { RepositoryStatsMetricGroup } from "./RepositoryStatsMetricGroup";
import { TrafficMetricGroup } from "./TrafficMetricGroup";

describe("MetricSelector groups", () => {
  it("composes single-select ranking groups", async () => {
    const user = userEvent.setup();
    const onChange = vi.fn();
    render(<MetricSelector mode="single" value="STARS" onChange={onChange} />);
    expect(screen.getByText("Metric")).toBeInTheDocument();
    expect(screen.getByText("Repository stats:")).toBeInTheDocument();
    expect(screen.getByText("Traffic:")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Views" }));
    expect(onChange).toHaveBeenCalledWith("VIEWS");
  });

  it("hides empty metric groups", () => {
    const { container: stats } = render(
      <RepositoryStatsMetricGroup metrics={["VIEWS"]} isSelected={() => false} onPick={vi.fn()} />,
    );
    expect(stats).toBeEmptyDOMElement();

    const { container: traffic } = render(
      <TrafficMetricGroup metrics={["STARS"]} isSelected={() => false} onPick={vi.fn()} />,
    );
    expect(traffic).toBeEmptyDOMElement();
  });

  it("disables unselected metrics at multi-select limit", async () => {
    const user = userEvent.setup();
    const onToggle = vi.fn();
    render(
      <MetricSelector
        available={["STARS", "FORKS", "WATCHERS", "VIEWS"]}
        selected={["STARS", "FORKS", "VIEWS"]}
        format="COMPACT"
        onToggle={onToggle}
      />,
    );
    expect(screen.getByRole("button", { name: "Watchers" })).toBeDisabled();
    await user.click(screen.getByRole("button", { name: "Stars" }));
    expect(onToggle).toHaveBeenCalledWith("STARS");
  });

  it("allows selecting all eight repository statistics metrics", () => {
    const available = [
      "STARS",
      "FORKS",
      "WATCHERS",
      "CONTRIBUTORS",
      "VIEWS",
      "VISITORS",
      "CLONES",
      "UNIQUE_CLONERS",
    ] as const;
    render(
      <MetricSelector
        available={[...available]}
        selected={[...available]}
        format="STATISTICS_CARD"
        onToggle={vi.fn()}
      />,
    );
    expect(screen.getByText("Selected 8 of 8")).toBeInTheDocument();
    for (const name of [
      "Stars",
      "Forks",
      "Watchers",
      "Contributors",
      "Views",
      "Visitors",
      "Clones",
      "Unique cloners",
    ]) {
      expect(screen.getByRole("button", { name })).not.toBeDisabled();
    }
  });

  it("keeps Profile views and Views selectable together under the Profile cap", () => {
    const { container } = render(
      <ProfileMetricGroup metrics={["STARS"]} isSelected={() => false} onPick={vi.fn()} />,
    );
    expect(container).toBeEmptyDOMElement();

    render(
      <MetricSelector
        available={[...PROFILE_METRICS]}
        selected={[...PROFILE_METRICS]}
        format="STATISTICS_CARD"
        limit={PROFILE_METRICS.length}
        onToggle={vi.fn()}
      />,
    );
    expect(
      screen.getByText(`Selected ${PROFILE_METRICS.length} of ${PROFILE_METRICS.length}`),
    ).toBeInTheDocument();
    expect(screen.getByText("Profile:")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Profile views" })).not.toBeDisabled();
    expect(screen.getByRole("button", { name: "Views" })).not.toBeDisabled();
    expect(screen.getByRole("button", { name: "Repositories" })).not.toBeDisabled();
  });
});
