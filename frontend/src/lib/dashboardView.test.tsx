import { describe, expect, it } from "vitest";
import { repositoryHref, repositoryLabel, type DashboardViewOptions } from "./dashboardView";

describe("repositoryHref", () => {
  it("prefers a custom mapper, then fullName, then root", () => {
    const custom: DashboardViewOptions = {
      repositoryHref: (id) => `/custom/${id}`,
    };
    expect(repositoryHref(custom, 13, "Alpha/project")).toBe("/custom/13");
    expect(repositoryHref({}, 13, "Alpha/project")).toBe("/Alpha/project");
    expect(repositoryHref({}, 13, null)).toBe("/");
    expect(repositoryHref({}, 13)).toBe("/");
  });
});

describe("repositoryLabel", () => {
  it("keeps fullName on multi-owner lists and strips owner on owner pages", () => {
    expect(repositoryLabel("northstar/audit-ledger")).toBe("northstar/audit-ledger");
    expect(repositoryLabel("northstar/audit-ledger", {})).toBe("northstar/audit-ledger");
    expect(repositoryLabel("northstar/audit-ledger", { omitOwnerPrefix: true })).toBe(
      "audit-ledger",
    );
    expect(repositoryLabel("bare", { omitOwnerPrefix: true })).toBe("bare");
    expect(repositoryLabel(null, { omitOwnerPrefix: true })).toBe("");
  });
});
