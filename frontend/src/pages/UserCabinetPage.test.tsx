import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AuthProvider } from "../lib/AuthContext";
import { anonymousMe } from "../lib/auth";
import UserCabinetPage from "./UserCabinetPage";

const { loadMe, listUserRepositories } = vi.hoisted(() => ({
  loadMe: vi.fn(),
  listUserRepositories: vi.fn(),
}));

vi.mock("../lib/auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/auth")>();
  return { ...actual, loadMe };
});

vi.mock("../lib/userGitHubAccessApi", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/userGitHubAccessApi")>();
  return { ...actual, listUserRepositories };
});

afterEach(() => cleanup());

beforeEach(() => {
  loadMe.mockReset();
  listUserRepositories.mockReset();
});

describe("UserCabinetPage", () => {
  it("asks guests to sign in", async () => {
    loadMe.mockResolvedValue(anonymousMe);
    render(
      <MemoryRouter>
        <AuthProvider>
          <UserCabinetPage />
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("heading", { name: "Sign in required" })).toBeInTheDocument();
  });

  it("shows empty CTA when no personal token", async () => {
    loadMe.mockResolvedValue({
      ...anonymousMe,
      authenticated: true,
      userId: "9",
      displayName: "Newcomer",
      roles: ["USER"],
      githubAccessConfigured: false,
      trackedRepositoryCount: 0,
    });
    render(
      <MemoryRouter>
        <AuthProvider>
          <UserCabinetPage />
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("heading", { name: "Your repositories" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Add GitHub token" })).toHaveAttribute(
      "href",
      "/me/github-access",
    );
    expect(listUserRepositories).not.toHaveBeenCalled();
  });

  it("lists discovered memberships after PAT", async () => {
    loadMe.mockResolvedValue({
      ...anonymousMe,
      authenticated: true,
      userId: "9",
      displayName: "Newcomer",
      roles: ["USER"],
      githubAccessConfigured: true,
      trackedRepositoryCount: 0,
    });
    listUserRepositories.mockResolvedValue([
      {
        id: 1,
        githubId: 11,
        fullName: "acme/demo",
        visibility: "PRIVATE",
        trackingEnabled: false,
        accountAccessible: true,
      },
    ]);
    render(
      <MemoryRouter>
        <AuthProvider>
          <UserCabinetPage />
        </AuthProvider>
      </MemoryRouter>,
    );
    await waitFor(() => expect(listUserRepositories).toHaveBeenCalled());
    expect(await screen.findByText("acme/demo")).toBeInTheDocument();
    expect(screen.getByRole("checkbox")).not.toBeChecked();
  });
});
