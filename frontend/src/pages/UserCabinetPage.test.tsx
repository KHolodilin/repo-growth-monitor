import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AuthProvider } from "../lib/AuthContext";
import { anonymousMe } from "../lib/auth";
import UserCabinetPage from "./UserCabinetPage";

const { loadMe, listUserRepositories, refreshUserRepositories, setUserRepositoryTracking } =
  vi.hoisted(() => ({
    loadMe: vi.fn(),
    listUserRepositories: vi.fn(),
    refreshUserRepositories: vi.fn(),
    setUserRepositoryTracking: vi.fn(),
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
    setUserRepositoryTracking,
  };
});

afterEach(() => cleanup());

beforeEach(() => {
  loadMe.mockReset();
  listUserRepositories.mockReset();
  refreshUserRepositories.mockReset();
  setUserRepositoryTracking.mockReset();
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

  it("discovers repositories and toggles tracking", async () => {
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
        trackingEnabled: false,
        accountAccessible: true,
      },
    ]);
    refreshUserRepositories.mockResolvedValue({ coalesced: false, credentialRef: "user-9" });
    setUserRepositoryTracking.mockResolvedValue({
      id: 1,
      githubId: 11,
      fullName: "acme/demo",
      visibility: "PRIVATE",
      trackingEnabled: true,
      accountAccessible: true,
    });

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

    await userEvent.click(screen.getByRole("checkbox"));
    await waitFor(() => expect(setUserRepositoryTracking).toHaveBeenCalledWith(1, true));
    expect(screen.getByRole("checkbox")).toBeChecked();
  });

  it("surfaces discover and tracking failures for inaccessible repos", async () => {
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
        trackingEnabled: true,
        accountAccessible: false,
      },
    ]);
    refreshUserRepositories
      .mockRejectedValueOnce(new Error("refresh boom"))
      .mockRejectedValueOnce("refresh boom");
    setUserRepositoryTracking
      .mockRejectedValueOnce(new Error("track boom"))
      .mockRejectedValueOnce("track boom");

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
    await userEvent.click(screen.getByRole("checkbox"));
    expect(await screen.findByRole("alert")).toHaveTextContent("track boom");
    await userEvent.click(screen.getByRole("checkbox"));
    expect(await screen.findByRole("alert")).toHaveTextContent("Tracking update failed");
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

  it("keeps tracking updates when the list is already loaded", async () => {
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
        trackingEnabled: false,
        accountAccessible: true,
      },
      {
        id: 2,
        githubId: 22,
        fullName: "acme/other",
        visibility: "PUBLIC",
        trackingEnabled: false,
        accountAccessible: true,
      },
    ]);
    setUserRepositoryTracking.mockResolvedValue({
      id: 1,
      githubId: 11,
      fullName: "acme/demo",
      visibility: "PRIVATE",
      trackingEnabled: true,
      accountAccessible: true,
    });
    render(
      <MemoryRouter>
        <AuthProvider>
          <UserCabinetPage />
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByText("acme/other")).toBeInTheDocument();
    const boxes = screen.getAllByRole("checkbox");
    expect(boxes).toHaveLength(2);
    await userEvent.click(boxes[0]);
    await waitFor(() => expect(setUserRepositoryTracking).toHaveBeenCalledWith(1, true));
    expect(boxes[0]).toBeChecked();
    expect(boxes[1]).not.toBeChecked();
  });
});
