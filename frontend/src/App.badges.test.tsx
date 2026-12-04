import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import App from "./App";
import { anonymousMe } from "./lib/auth";

const { loadMe, api, findOwnerByLogin, listAdminOwners } = vi.hoisted(() => ({
  loadMe: vi.fn(),
  api: vi.fn(),
  findOwnerByLogin: vi.fn(),
  listAdminOwners: vi.fn(),
}));

vi.mock("./lib/auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("./lib/auth")>();
  return { ...actual, loadMe, signOut: vi.fn() };
});

vi.mock("./lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("./lib/api")>();
  return { ...actual, api };
});

vi.mock("./lib/catalogApi", async (importOriginal) => {
  const actual = await importOriginal<typeof import("./lib/catalogApi")>();
  return { ...actual, findOwnerByLogin };
});

vi.mock("./lib/ownerGitHubAccessApi", async (importOriginal) => {
  const actual = await importOriginal<typeof import("./lib/ownerGitHubAccessApi")>();
  return { ...actual, listAdminOwners };
});


vi.mock("./lib/badges/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("./lib/badges/api")>();
  return {
    ...actual,
    listOwnerBadges: vi.fn().mockResolvedValue({ items: [], nextCursor: null }),
    previewBadge: vi.fn().mockResolvedValue("<svg/>"),
  };
});

const adminMe = {
  ...anonymousMe,
  authenticated: true,
  userId: "1",
  displayName: "Admin",
  roles: ["USER", "ADMIN"],
  actions: ["MUTATE"],
  ownerLogin: "Alpha",
};

describe("App badges admin routes", () => {
  it("requires admin for /admin/owners/:owner/badges", async () => {
    loadMe.mockImplementation(() => new Promise(() => undefined));
    render(
      <MemoryRouter initialEntries={["/admin/owners/Alpha/badges"]}>
        <App />
      </MemoryRouter>,
    );
    expect(await screen.findAllByRole("status")).not.toHaveLength(0);
    cleanup();

    loadMe.mockResolvedValue(anonymousMe);
    api.mockResolvedValue({ items: [], nextCursor: null });
    render(
      <MemoryRouter initialEntries={["/admin/owners/Alpha/badges"]}>
        <App />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("heading", { name: "Sign in required" })).toBeInTheDocument();
    cleanup();

    loadMe.mockResolvedValue({
      ...anonymousMe,
      authenticated: true,
      userId: "9",
      displayName: "Registered",
      roles: ["USER"],
      actions: [],
      ownerLogin: null,
    });
    listAdminOwners.mockResolvedValue([]);
    render(
      <MemoryRouter initialEntries={["/admin/owners/Alpha/badges"]}>
        <App />
      </MemoryRouter>,
    );
    expect(
      await screen.findByRole("heading", { name: "GitHub access unavailable" }),
    ).toBeInTheDocument();
    cleanup();

    loadMe.mockResolvedValue(adminMe);
    listAdminOwners.mockResolvedValue([
      { id: 1, login: "Alpha", type: "USER", canManageGitHubAccess: true },
    ]);
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockResolvedValue({ items: [], nextCursor: null });
    render(
      <MemoryRouter initialEntries={["/admin/owners/Alpha/badges"]}>
        <App />
      </MemoryRouter>,
    );
    await waitFor(() => expect(screen.getByRole("tab", { name: "Profile" })).toBeInTheDocument());
    cleanup();

    loadMe.mockImplementation(() => new Promise(() => undefined));
    render(
      <MemoryRouter initialEntries={["/"]}>
        <App />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("status")).toHaveTextContent("Checking access");
    cleanup();

    loadMe.mockImplementation(() => new Promise(() => undefined));
    render(
      <MemoryRouter initialEntries={["/Alpha"]}>
        <App />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("status")).toHaveTextContent("Checking access");
    cleanup();

    loadMe.mockResolvedValue({
      ...anonymousMe,
      authenticated: true,
      userId: "2",
      displayName: "User",
      roles: ["USER"],
      actions: [],
    });
    api.mockResolvedValue({ items: [], nextCursor: null });
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    render(
      <MemoryRouter initialEntries={["/Alpha"]}>
        <App />
      </MemoryRouter>,
    );
    await waitFor(() => expect(findOwnerByLogin).toHaveBeenCalled());
    cleanup();

    loadMe.mockResolvedValue(adminMe);
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockResolvedValue({ items: [], nextCursor: null });
    render(
      <MemoryRouter initialEntries={["/admin/badges"]}>
        <App />
      </MemoryRouter>,
    );
    await waitFor(() => expect(screen.getByRole("tab", { name: "Profile" })).toBeInTheDocument());
    cleanup();

    loadMe.mockResolvedValue(anonymousMe);
    api.mockResolvedValue({ items: [], nextCursor: null });
    render(
      <MemoryRouter initialEntries={["/"]}>
        <App />
      </MemoryRouter>,
    );
    await waitFor(() => expect(loadMe).toHaveBeenCalled());
    expect(
      screen.queryByRole("heading", { name: "Admin access required" }),
    ).not.toBeInTheDocument();
  });
});
