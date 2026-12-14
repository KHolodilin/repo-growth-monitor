import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { ComparisonSeries } from "./ComparisonSeries";

describe("ComparisonSeries", () => {
  it("lists compared repositories with swatches", () => {
    render(
      <ComparisonSeries
        series={[
          { key: "repo:1", name: "alpha/one" },
          { key: "repo:2", name: "alpha/two" },
        ]}
      />,
    );
    expect(screen.getByLabelText("Compared repositories")).toBeInTheDocument();
    expect(screen.getByText("alpha/one")).toBeInTheDocument();
    expect(screen.getByText("alpha/two")).toBeInTheDocument();
  });
});
