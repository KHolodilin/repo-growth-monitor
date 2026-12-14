import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AuthProvider } from "../lib/AuthContext";
import { anonymousMe } from "../lib/auth";
import { PublicAccountMenu } from "./AccountMenu";

const { loadMe, signOut, listAdminOwners } = vi.hoisted(() => ({
  loadMe: vi.fn(),
  signOut: vi.fn(),
  listAdminOwners: vi.fn(),
}));

vi.mock("../lib/auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/auth")>();
  return { ...actual, loadMe, signOut };
});

vi.mock("../lib/ownerGitHubAccessApi", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/ownerGitHubAccessApi")>();
  return { ...actual, listAdminOwners };
});

const ownerAdminMe = {
  ...anonymousMe,
  authenticated: true,
  userId: "9",
  displayName: "Alex",
  roles: ["USER"],
  actions: [],
  ownerLogin: null,
};

beforeEach(() => {
  loadMe.mockReset();
  signOut.mockReset();
  listAdminOwners.mockReset();
  loadMe.mockResolvedValue(anonymousMe);
  listAdminOwners.mockResolvedValue([]);
  signOut.mockResolvedValue(undefined);
});

afterEach(() => cleanup());

describe("PublicAccountMenu", () => {
  it("keeps the guest Sign in control", async () => {
    render(
      <MemoryRouter>
        <AuthProvider>
          <PublicAccountMenu />
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("link", { name: "Sign in with GitHub" })).toHaveAttribute(
      "href",
      "/login",
    );
  });

  it("shows GitHub access for authenticated users with canManageGitHubAccess", async () => {
    const user = userEvent.setup();
    loadMe.mockResolvedValue(ownerAdminMe);
    listAdminOwners.mockResolvedValue([
      { id: 1, login: "northstar", type: "USER", canManageGitHubAccess: true },
    ]);
    render(
      <MemoryRouter>
        <AuthProvider>
          <PublicAccountMenu />
        </AuthProvider>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByText("Alex")).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: "GitHub access" })).toHaveAttribute(
      "href",
      "/admin/github-access",
    );
    await user.click(screen.getByRole("menuitem", { name: "Sign out" }));
    await waitFor(() => expect(signOut).toHaveBeenCalled());
  });

  it("keeps GitHub access when the user cannot manage any owner yet", async () => {
    const user = userEvent.setup();
    loadMe.mockResolvedValue(ownerAdminMe);
    listAdminOwners.mockResolvedValue([
      { id: 1, login: "northstar", type: "USER", canManageGitHubAccess: false },
    ]);
    render(
      <MemoryRouter>
        <AuthProvider>
          <PublicAccountMenu />
        </AuthProvider>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menuitem", { name: "GitHub access" })).toHaveAttribute(
      "href",
      "/admin/github-access",
    );
    expect(screen.getByRole("menuitem", { name: "Sign out" })).toBeInTheDocument();
  });

  it("keeps GitHub access when admin-owners fails", async () => {
    const user = userEvent.setup();
    loadMe.mockResolvedValue(ownerAdminMe);
    listAdminOwners.mockRejectedValue(new Error("down"));
    render(
      <MemoryRouter>
        <AuthProvider>
          <PublicAccountMenu />
        </AuthProvider>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menuitem", { name: "GitHub access" })).toHaveAttribute(
      "href",
      "/admin/github-access",
    );
  });

  it("closes on Escape and outside click", async () => {
    const user = userEvent.setup();
    loadMe.mockResolvedValue(ownerAdminMe);
    listAdminOwners.mockResolvedValue([
      { id: 1, login: "northstar", type: "USER", canManageGitHubAccess: true },
      { id: 2, login: "acme", type: "ORGANIZATION", canManageGitHubAccess: true },
    ]);
    render(
      <MemoryRouter>
        <AuthProvider>
          <div>
            <p>outside</p>
            <PublicAccountMenu />
          </div>
        </AuthProvider>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menuitem", { name: "GitHub access" })).toHaveAttribute(
      "href",
      "/admin/github-access",
    );
    await user.keyboard("{Escape}");
    expect(screen.queryByRole("menu")).not.toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Account menu" }));
    expect(screen.getByRole("menu")).toBeInTheDocument();
    await user.click(screen.getByText("outside"));
    expect(screen.queryByRole("menu")).not.toBeInTheDocument();
  });

  it("falls back to userId identity and empty loginUrl guest href", async () => {
    const user = userEvent.setup();
    loadMe.mockResolvedValue({
      ...ownerAdminMe,
      displayName: "   ",
      userId: "42",
    });
    listAdminOwners.mockResolvedValue([]);
    render(
      <MemoryRouter>
        <AuthProvider>
          <PublicAccountMenu />
        </AuthProvider>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Account menu" }));
    expect(screen.getByText("42")).toBeInTheDocument();
    cleanup();

    loadMe.mockResolvedValue({ ...anonymousMe, loginUrl: "" });
    render(
      <MemoryRouter>
        <AuthProvider>
          <PublicAccountMenu />
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("link", { name: "Sign in with GitHub" })).toHaveAttribute(
      "href",
      "/login",
    );
  });
});
