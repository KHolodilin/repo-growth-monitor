import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AuthProvider } from "../lib/AuthContext";
import { anonymousMe } from "../lib/auth";
import UserCabinetPage from "./UserCabinetPage";

const { loadMe, listUserRepositories, refreshUserRepositories } = vi.hoisted(() => ({
  loadMe: vi.fn(),
  listUserRepositories: vi.fn(),
  refreshUserRepositories: vi.fn(),
}));

vi.mock("../lib/auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/auth")>();
  return { ...actual, loadMe };
});

vi.mock("../lib/userGitHubAccessApi", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/userGitHubAccessApi")>();
  return {
    ...actual,
    listUserRepositories,
    refreshUserRepositories,
  };
});

afterEach(() => cleanup());

beforeEach(() => {
  loadMe.mockReset();
  listUserRepositories.mockReset();
  refreshUserRepositories.mockReset();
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

  it("shows list load errors", async () => {
    loadMe.mockResolvedValue({
      ...anonymousMe,
      authenticated: true,
      userId: "9",
      displayName: "Newcomer",
      roles: ["USER"],
      githubAccessConfigured: true,
      trackedRepositoryCount: 0,
    });
    listUserRepositories.mockRejectedValue(new Error("list boom"));
    render(
      <MemoryRouter>
        <AuthProvider>
          <UserCabinetPage />
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("alert")).toHaveTextContent("list boom");
    cleanup();

    loadMe.mockResolvedValue({
      ...anonymousMe,
      authenticated: true,
      userId: "9",
      displayName: "Newcomer",
      roles: ["USER"],
      githubAccessConfigured: true,
      trackedRepositoryCount: 0,
    });
    listUserRepositories.mockRejectedValue("list boom");
    render(
      <MemoryRouter>
        <AuthProvider>
          <UserCabinetPage />
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("alert")).toHaveTextContent("Failed to load repositories");
  });

  it("falls back to /login when guest loginUrl is empty", async () => {
    loadMe.mockResolvedValue({ ...anonymousMe, loginUrl: "" });
    render(
      <MemoryRouter>
        <AuthProvider>
          <UserCabinetPage />
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("link", { name: "Sign in" })).toHaveAttribute("href", "/login");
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
      trackedRepositoryCount: 1,
    });
    listUserRepositories.mockResolvedValue([
      {
        id: 1,
        githubId: 11,
        fullName: "acme/demo",
        visibility: "PRIVATE",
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
    expect(screen.queryByRole("checkbox")).not.toBeInTheDocument();
    expect(screen.getByText(/Repositories: 1/)).toBeInTheDocument();
  });

  it("discovers repositories without personal Track toggles", async () => {
    loadMe.mockResolvedValue({
      ...anonymousMe,
      authenticated: true,
      userId: "9",
      displayName: "Newcomer",
      roles: ["USER"],
      githubAccessConfigured: true,
      trackedRepositoryCount: 0,
    });
    listUserRepositories.mockResolvedValueOnce([]).mockResolvedValueOnce([
      {
        id: 1,
        githubId: 11,
        fullName: "acme/demo",
        visibility: "PRIVATE",
        accountAccessible: true,
      },
    ]);
    refreshUserRepositories.mockResolvedValue({ coalesced: false, credentialRef: "user-9" });

    render(
      <MemoryRouter>
        <AuthProvider>
          <UserCabinetPage />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(await screen.findByText(/No repositories discovered yet/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Discover repositories" }));
    await waitFor(() => expect(refreshUserRepositories).toHaveBeenCalled());
    expect(await screen.findByText("acme/demo")).toBeInTheDocument();
    expect(screen.queryByRole("checkbox")).not.toBeInTheDocument();
  });

  it("surfaces discover failures for inaccessible repos", async () => {
    loadMe.mockResolvedValue({
      ...anonymousMe,
      authenticated: true,
      userId: "9",
      displayName: "Newcomer",
      roles: ["USER"],
      githubAccessConfigured: true,
      trackedRepositoryCount: 1,
    });
    listUserRepositories.mockResolvedValue([
      {
        id: 2,
        githubId: 22,
        fullName: "acme/gone",
        visibility: "PRIVATE",
        accountAccessible: false,
      },
    ]);
    refreshUserRepositories
      .mockRejectedValueOnce(new Error("refresh boom"))
      .mockRejectedValueOnce("refresh boom");

    render(
      <MemoryRouter>
        <AuthProvider>
          <UserCabinetPage />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(await screen.findByText(/inaccessible/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Discover repositories" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("refresh boom");
    await userEvent.click(screen.getByRole("button", { name: "Discover repositories" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Refresh failed");
  });

  it("shows a loading skeleton while auth resolves", () => {
    loadMe.mockImplementation(() => new Promise(() => undefined));
    render(
      <MemoryRouter>
        <AuthProvider>
          <UserCabinetPage />
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(document.querySelector(".animate-pulse")).toBeTruthy();
  });
});
