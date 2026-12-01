import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { MetricSelector } from "./MetricSelector";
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
      <RepositoryStatsMetricGroup
        metrics={["VIEWS"]}
        isSelected={() => false}
        onPick={vi.fn()}
      />,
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
});
