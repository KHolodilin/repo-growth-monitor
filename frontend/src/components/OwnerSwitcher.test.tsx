import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import { OwnerSwitcher } from "./OwnerSwitcher";
import type { AdminOwner } from "../lib/ownerGitHubAccessApi";

const navigate = vi.fn();
const useIsMobileChart = vi.fn(() => false);

vi.mock("react-router-dom", async (importOriginal) => {
  const actual = await importOriginal<typeof import("react-router-dom")>();
  return {
    ...actual,
    useNavigate: () => navigate,
  };
});

vi.mock("../lib/useMediaQuery", () => ({
  useIsMobileChart: () => useIsMobileChart(),
}));

const owners: AdminOwner[] = [
  { id: 1, login: "northstar", type: "USER", canManageGitHubAccess: true },
  { id: 2, login: "acme", type: "ORGANIZATION", canManageGitHubAccess: true },
  { id: 3, login: "orbit", type: "USER", canManageGitHubAccess: true },
];

afterEach(() => {
  cleanup();
  navigate.mockReset();
  useIsMobileChart.mockReturnValue(false);
});

describe("OwnerSwitcher", () => {
  it("still shows Switch owner when only one owner is available", async () => {
    const user = userEvent.setup();
    render(
      <MemoryRouter>
        <OwnerSwitcher
          owners={[owners[0]]}
          currentLogin="northstar"
          hrefFor={(owner) => `/admin/owners/${owner.login}/github-access`}
        />
      </MemoryRouter>,
    );
    await user.click(screen.getByRole("button", { name: "Switch owner" }));
    expect(screen.getByText("Switch owner")).toBeInTheDocument();
    expect(screen.getByRole("option", { name: /northstar/i })).toBeInTheDocument();
  });

  it("opens Switch owner menu with search and selects another owner", async () => {
    const user = userEvent.setup();
    render(
      <MemoryRouter>
        <OwnerSwitcher
          owners={owners}
          currentLogin="northstar"
          hrefFor={(owner) => `/admin/owners/${owner.login}/github-access`}
        />
      </MemoryRouter>,
    );
    await user.click(screen.getByRole("button", { name: "Switch owner" }));
    expect(screen.getByText("Switch owner")).toBeInTheDocument();
    expect(screen.getByPlaceholderText("Search owners")).toBeInTheDocument();
    await user.type(screen.getByPlaceholderText("Search owners"), "acm");
    expect(screen.getByRole("option", { name: /acme/i })).toBeInTheDocument();
    expect(screen.queryByRole("option", { name: /orbit/i })).not.toBeInTheDocument();
    await user.click(screen.getByRole("option", { name: /acme/i }));
    expect(navigate).toHaveBeenCalledWith("/admin/owners/acme/github-access", { replace: false });
  });

  it("covers keyboard navigation, empty search, Escape and outside click", async () => {
    const user = userEvent.setup();
    render(
      <MemoryRouter>
        <div>
          <p>outside</p>
          <OwnerSwitcher
            owners={owners}
            currentLogin="northstar"
            hrefFor={(owner) => `/admin/owners/${owner.login}/github-access`}
          />
        </div>
      </MemoryRouter>,
    );
    const toggle = screen.getByRole("button", { name: "Switch owner" });
    await user.click(toggle);
    await user.click(toggle);
    expect(screen.queryByPlaceholderText("Search owners")).not.toBeInTheDocument();

    await user.click(toggle);
    await user.type(screen.getByPlaceholderText("Search owners"), "zzz");
    expect(screen.getByText("No owners found")).toBeInTheDocument();
    await user.clear(screen.getByPlaceholderText("Search owners"));

    const search = screen.getByPlaceholderText("Search owners");
    fireEvent.keyDown(search, { key: "ArrowDown" });
    fireEvent.keyDown(search, { key: "ArrowUp" });
    fireEvent.keyDown(search, { key: "Enter" });
    expect(navigate).toHaveBeenCalled();

    await user.click(toggle);
    fireEvent.keyDown(document, { key: "Escape" });
    expect(screen.queryByPlaceholderText("Search owners")).not.toBeInTheDocument();

    await user.click(toggle);
    fireEvent.mouseDown(screen.getByText("outside"));
    expect(screen.queryByPlaceholderText("Search owners")).not.toBeInTheDocument();
  });

  it("positions the menu on mobile viewports", async () => {
    const user = userEvent.setup();
    useIsMobileChart.mockReturnValue(true);
    render(
      <MemoryRouter>
        <OwnerSwitcher
          owners={owners}
          currentLogin="orbit"
          hrefFor={(owner) => `/admin/owners/${owner.login}/github-access`}
        />
      </MemoryRouter>,
    );
    await user.click(screen.getByRole("button", { name: "Switch owner" }));
    expect(screen.getByPlaceholderText("Search owners")).toBeInTheDocument();
    expect(screen.getByRole("option", { name: /orbit/i })).toHaveAttribute("aria-selected", "true");
    fireEvent.resize(window);
  });
});
