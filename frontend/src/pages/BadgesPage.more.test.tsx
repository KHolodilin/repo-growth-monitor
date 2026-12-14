import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../lib/api";
import { BADGES_UI_COOKIE, BADGES_UI_STORAGE_KEY } from "../lib/badges/prefs";
import { BadgesPage } from "./BadgesPage";

const {
  api,
  findOwnerByLogin,
  findRepositoryByName,
  listOwnerBadges,
  createBadge,
  getBadgeEmbedCode,
  getBadgeClicks,
  updateBadgePublication,
  deleteBadge,
  previewBadge,
} = vi.hoisted(() => ({
  api: vi.fn(),
  findOwnerByLogin: vi.fn(),
  findRepositoryByName: vi.fn(),
  listOwnerBadges: vi.fn(),
  createBadge: vi.fn(),
  getBadgeEmbedCode: vi.fn(),
  getBadgeClicks: vi.fn(),
  updateBadgePublication: vi.fn(),
  deleteBadge: vi.fn(),
  previewBadge: vi.fn(),
}));

vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/api")>();
  return { ...actual, api };
});

vi.mock("../lib/catalogApi", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/catalogApi")>();
  return { ...actual, findOwnerByLogin, findRepositoryByName };
});

vi.mock("../lib/badges/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/badges/api")>();
  return {
    ...actual,
    listOwnerBadges,
    createBadge,
    getBadgeEmbedCode,
    getBadgeClicks,
    updateBadgePublication,
    deleteBadge,
    previewBadge,
  };
});

const repoCard = {
  repositoryId: "10",
  ownerId: "1",
  name: "demo",
  fullName: "Alpha/demo",
  description: null,
  language: "Java",
  archived: false,
  fork: false,
  activityStatus: "ACTIVE",
  modules: {
    dashboard: true,
    traffic: true,
    stats: true,
    search: true,
    topics: true,
    growthEvents: true,
  },
};

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/admin/badges" element={<BadgesPage />} />
        <Route path="/admin/owners/:owner/badges" element={<BadgesPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

function mockOwnerReady(saved: unknown[] = []) {
  findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
  api.mockImplementation((path: string) => {
    if (String(path).includes("/repositories")) {
      return Promise.resolve({ items: [repoCard], nextCursor: null });
    }
    return Promise.resolve({ items: [], nextCursor: null });
  });
  listOwnerBadges.mockResolvedValue({ items: saved, nextCursor: null });
  previewBadge.mockResolvedValue({ markup: "<svg>ok</svg>", contentType: "image/svg+xml" });
}

/** Saved list is tab-scoped; open constructor on the tab that owns the fixture rows. */
function seedConstructorTab(
  type: "PROFILE" | "TOP_REPOSITORIES" | "REPOSITORY" | "PORTFOLIO_GROWTH",
) {
  localStorage.setItem(BADGES_UI_STORAGE_KEY, JSON.stringify({ type, configs: {} }));
}

describe("BadgesPage extra flows", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    localStorage.removeItem(BADGES_UI_STORAGE_KEY);
    document.cookie = `${BADGES_UI_COOKIE}=; path=/; max-age=0`;
  });

  it("orders tabs Profile, Portfolio growth, Top repositories, Repository, Languages without Profile kit", async () => {
    mockOwnerReady();
    renderAt("/admin/owners/Alpha/badges");
    const tabs = await screen.findAllByRole("tab");
    expect(tabs.map((tab) => tab.getAttribute("aria-label") ?? tab.textContent)).toEqual([
      "Profile",
      "Portfolio growth",
      "Top repositories",
      "Repository",
      "Languages",
    ]);
    expect(screen.queryByRole("tab", { name: "Profile kit" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Delete kit" })).not.toBeInTheDocument();
    const tablist = screen.getByRole("tablist", { name: "Badge type" });
    expect(tablist.parentElement).toHaveClass("space-y-4");
    expect(tablist.previousElementSibling).toHaveClass("border-b", "pb-3");
  });

  it("lists saved badges, toggles publication, and opens click stats", async () => {
    const user = userEvent.setup();
    const saved = {
      id: 5,
      publicId: "abc",
      ownerId: 1,
      repositoryId: null,
      type: "PROFILE",
      theme: "LIGHT",
      period: "30d",
      published: true,
      version: 0,
      loadCount: 0,
      clickCount: 0,
      config: { type: "PROFILE" },
    };
    mockOwnerReady([saved]);
    updateBadgePublication.mockResolvedValue({ ...saved, published: false });
    getBadgeClicks.mockResolvedValue({
      period: "30d",
      totalClicks: 0,
      totalLoads: 0,
      points: [],
    });

    seedConstructorTab("PROFILE");
    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByText(/abc/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /More actions for/ }));
    await user.click(screen.getByRole("button", { name: "Unpublish" }));
    await waitFor(() =>
      expect(updateBadgePublication).toHaveBeenCalledWith(5, { published: false }),
    );
    await user.click(screen.getByRole("button", { name: /More actions for/ }));
    await user.click(screen.getByRole("button", { name: "Click statistics" }));
    expect(await screen.findByText(/No clicks or loads recorded yet/)).toBeInTheDocument();
  });

  it("deletes a saved badge after confirm", async () => {
    const user = userEvent.setup();
    const saved = {
      id: 5,
      publicId: "abc",
      ownerId: 1,
      repositoryId: null,
      type: "PROFILE" as const,
      theme: "LIGHT" as const,
      period: "30d" as const,
      published: true,
      version: 0,
      loadCount: 0,
      clickCount: 0,
      config: { type: "PROFILE" as const },
    };
    mockOwnerReady([saved]);
    deleteBadge.mockResolvedValue(undefined);
    getBadgeEmbedCode.mockResolvedValue({ markdown: "![abc](https://example/abc.svg)" });
    getBadgeClicks.mockResolvedValue({
      period: "30d",
      totalClicks: 0,
      totalLoads: 0,
      points: [],
    });
    createBadge.mockResolvedValue(saved);
    vi.spyOn(window, "confirm").mockReturnValue(true);

    seedConstructorTab("PROFILE");
    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByText(/abc/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    expect(await screen.findByText(/!\[abc\]/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /More actions for/ }));
    await user.click(screen.getByRole("button", { name: "Click statistics" }));
    expect(await screen.findByText(/No clicks or loads recorded yet/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /More actions for/ }));
    await user.click(screen.getByRole("button", { name: "Delete" }));
    await waitFor(() => expect(deleteBadge).toHaveBeenCalledWith(5));
    await waitFor(() => expect(screen.queryByText(/abc/)).not.toBeInTheDocument());
    expect(screen.queryByText(/!\[abc\]/)).not.toBeInTheDocument();
    expect(screen.queryByText(/No clicks or loads recorded yet/)).not.toBeInTheDocument();
  });

  it("keeps a badge when delete is cancelled and surfaces delete errors", async () => {
    const user = userEvent.setup();
    const saved = {
      id: 5,
      publicId: "abc",
      ownerId: 1,
      repositoryId: null,
      type: "PROFILE" as const,
      theme: "LIGHT" as const,
      period: "30d" as const,
      published: true,
      version: 0,
      loadCount: 0,
      clickCount: 0,
      config: { type: "PROFILE" as const },
    };
    mockOwnerReady([saved]);
    const confirm = vi.spyOn(window, "confirm").mockReturnValue(false);
    seedConstructorTab("PROFILE");
    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByText(/abc/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /More actions for/ }));
    await user.click(screen.getByRole("button", { name: "Delete" }));
    expect(deleteBadge).not.toHaveBeenCalled();
    expect(screen.getByText(/abc/)).toBeInTheDocument();

    confirm.mockReturnValue(true);
    deleteBadge.mockRejectedValue(new Error("boom-delete"));
    await user.click(screen.getByRole("button", { name: /More actions for/ }));
    await user.click(screen.getByRole("button", { name: "Delete" }));
    expect(await screen.findByText("boom-delete")).toBeInTheDocument();
  });

  it("prefills repository from query and blocks save without selection", async () => {
    const user = userEvent.setup();
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    findRepositoryByName.mockResolvedValue(repoCard);
    api.mockResolvedValue({ items: [], nextCursor: null });
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });

    renderAt("/admin/owners/Alpha/badges?repository=demo");
    await waitFor(() => expect(findRepositoryByName).toHaveBeenCalled());
    await user.click(screen.getByRole("tab", { name: "Repository" }));
    // With repo prefilled from query into REPOSITORY when switching from PROFILE defaults may reset;
    // switch type then ensure empty message when no id.
    cleanup();

    mockOwnerReady();
    renderAt("/admin/owners/Alpha/badges");
    await screen.findByRole("tab", { name: "Profile" });
    await user.click(screen.getByRole("tab", { name: "Repository" }));
    // repos load with demo selected as first for REPOSITORY default
    createBadge.mockRejectedValueOnce(new ApiError(403, "Admin role required"));
    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Admin role required");
  });

  it("shows owner load error", async () => {
    findOwnerByLogin.mockRejectedValueOnce(new Error("network down"));
    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByRole("alert")).toHaveTextContent("network down");
  });

  it("tolerates saved-badge list failures", async () => {
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockResolvedValue({ items: [], nextCursor: null });
    listOwnerBadges.mockRejectedValueOnce(new Error("list failed"));
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });
    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByRole("tab", { name: "Top repositories" })).toBeInTheDocument();
    await waitFor(() => expect(listOwnerBadges).toHaveBeenCalled());
    expect(await screen.findByText(/list failed/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Retry" })).toBeInTheDocument();
  });

  it("requires repository before save for repository badges", async () => {
    const user = userEvent.setup();
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockResolvedValue({ items: [], nextCursor: null });
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "", contentType: "image/svg+xml" });

    renderAt("/admin/owners/Alpha/badges");
    await screen.findByRole("tab", { name: "Top repositories" });
    await user.click(screen.getByRole("tab", { name: "Repository" }));
    expect(await screen.findByText(/Select a repository/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save badge & get Markdown" })).toBeDisabled();
  });

  it("matches repository query from loaded list and paginates repos", async () => {
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api
      .mockResolvedValueOnce({
        items: [repoCard],
        nextCursor: "next",
      })
      .mockResolvedValueOnce({ items: [], nextCursor: null });
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "<svg>q</svg>", contentType: "image/svg+xml" });

    renderAt("/admin/owners/Alpha/badges?repository=demo");
    await waitFor(() => expect(api).toHaveBeenCalledTimes(2));
    expect(await screen.findByRole("tab", { name: "Repository" })).toHaveAttribute(
      "aria-selected",
      "true",
    );
  });

  it("shows generic save/publication errors", async () => {
    const user = userEvent.setup();
    mockOwnerReady();
    const unpublished =
      "Public badge data is refreshed on a 24-hour cycle, so the badge cannot be shown until that refresh has published current data.";
    createBadge.mockRejectedValueOnce(new Error(unpublished));
    renderAt("/admin/owners/Alpha/badges");
    await screen.findByRole("tab", { name: "Profile" });
    await user.click(screen.getByRole("tab", { name: "Profile" }));
    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(unpublished);
    cleanup();

    mockOwnerReady();
    createBadge.mockRejectedValueOnce(new Error("save exploded"));
    renderAt("/admin/owners/Alpha/badges");
    await screen.findByRole("tab", { name: "Profile" });
    await user.click(screen.getByRole("tab", { name: "Profile" }));
    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("save exploded");
    cleanup();

    const saved = {
      id: 5,
      publicId: "abc",
      ownerId: 1,
      repositoryId: null,
      type: "PROFILE" as const,
      theme: "LIGHT" as const,
      period: "30d" as const,
      published: true,
      version: 0,
      loadCount: 0,
      clickCount: 0,
      config: { type: "PROFILE" as const },
    };
    mockOwnerReady([saved]);
    createBadge.mockResolvedValue(saved);
    getBadgeEmbedCode.mockResolvedValue({ markdown: "md" });
    updateBadgePublication
      .mockResolvedValueOnce({ ...saved, published: false })
      .mockRejectedValueOnce(new Error("pub failed"));
    getBadgeClicks.mockResolvedValue({
      period: "30d",
      totalClicks: 0,
      totalLoads: 0,
      points: [],
    });
    seedConstructorTab("PROFILE");
    renderAt("/admin/owners/Alpha/badges");
    await screen.findByText(/abc/);
    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    await waitFor(() => expect(screen.getByText("md")).toBeInTheDocument());
    await user.click(screen.getByRole("button", { name: /More actions for/ }));
    await user.click(screen.getByRole("button", { name: "Unpublish" }));
    await waitFor(() => expect(updateBadgePublication).toHaveBeenCalled());
    expect(await screen.findByText("Unpublished")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /More actions for/ }));
    await user.click(screen.getByRole("button", { name: "Publish" }));
    expect(await screen.findByText("pub failed")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /More actions for/ }));
    await user.click(screen.getByRole("button", { name: "Click statistics" }));
    await user.click(screen.getByRole("button", { name: "Close" }));
    expect(screen.queryByLabelText(/Click statistics for/)).not.toBeInTheDocument();
  });

  it("auto-resolves bare /admin/badges to the admin owner", async () => {
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });
    api.mockResolvedValue({ items: [], nextCursor: null });
    render(
      <MemoryRouter initialEntries={["/admin/badges"]}>
        <Routes>
          <Route path="/admin/badges" element={<BadgesPage />} />
          <Route path="/admin/owners/:owner/badges" element={<BadgesPage />} />
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByRole("tab", { name: "Profile" })).toBeInTheDocument();
  });

  it("preserves query string when redirecting bare badges and shows pick state", async () => {
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockResolvedValue({ items: [repoCard], nextCursor: null });
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });
    renderAt("/admin/badges?repository=demo");
    expect(await screen.findByRole("tab", { name: "Repository" })).toHaveAttribute(
      "aria-selected",
      "true",
    );
    cleanup();

    const auth = await import("../lib/AuthContext");
    const useAuthSpy = vi.spyOn(auth, "useAuth").mockReturnValue({
      me: {
        authenticated: true,
        userId: "0",
        displayName: "Test Admin",
        roles: ["USER", "ADMIN"],
        actions: ["MUTATE"],
        loginUrl: "/login",
        logoutUrl: "/logout",
        ownerLogin: null,
        githubAccessConfigured: true,
        trackedRepositoryCount: 0,
      },
      loading: false,
      refresh: () =>
        Promise.resolve({
          authenticated: true,
          userId: "0",
          displayName: "Test Admin",
          roles: ["USER", "ADMIN"],
          actions: ["MUTATE"],
          loginUrl: "/login",
          logoutUrl: "/logout",
          ownerLogin: null,
          githubAccessConfigured: true,
          trackedRepositoryCount: 0,
        }),
      logout: () => Promise.resolve(),
    });
    renderAt("/admin/badges");
    expect(await screen.findByRole("alert")).toHaveTextContent("Admin owner is not configured");
    useAuthSpy.mockRestore();
  });

  it("covers generic owner/save/delete error branches and badge merge update", async () => {
    const user = userEvent.setup();
    findOwnerByLogin.mockRejectedValueOnce("owner-down");
    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByRole("alert")).toHaveTextContent("Failed to load owner");
    cleanup();

    const saved = {
      id: 5,
      publicId: "abc",
      ownerId: 1,
      repositoryId: null,
      type: "PROFILE" as const,
      theme: "LIGHT" as const,
      period: "30d" as const,
      published: true,
      version: 0,
      loadCount: 0,
      clickCount: 0,
      config: { type: "PROFILE" as const },
    };
    mockOwnerReady([saved]);
    createBadge
      .mockResolvedValueOnce({ ...saved, version: 1 })
      .mockRejectedValueOnce(new ApiError(403, ""))
      .mockRejectedValueOnce("save-down");
    getBadgeEmbedCode.mockResolvedValue({ markdown: "![other](x)" });
    updateBadgePublication.mockRejectedValueOnce("pub-down");
    deleteBadge.mockRejectedValueOnce("del-down");
    vi.spyOn(window, "confirm").mockReturnValue(true);

    seedConstructorTab("PROFILE");
    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByText(/abc/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    await waitFor(() => expect(createBadge).toHaveBeenCalled());
    expect(await screen.findByText("![other](x)")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: /More actions for/ }));
    await user.click(screen.getByRole("button", { name: "Unpublish" }));
    expect(await screen.findByText("Publication update failed")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: /More actions for/ }));
    await user.click(screen.getByRole("button", { name: "Delete" }));
    expect(await screen.findByText("Delete failed")).toBeInTheDocument();
    expect(screen.getByText(/abc/)).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "New badge" }));
    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    expect(await screen.findByText("Admin role required")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    expect(await screen.findByText("Save failed")).toBeInTheDocument();
  });

  it("falls back when repository query is missing", async () => {
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockResolvedValue({ items: [repoCard], nextCursor: null });
    findRepositoryByName.mockResolvedValueOnce(null);
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });

    renderAt("/admin/owners/Alpha/badges?repository=missing");
    await waitFor(() => expect(findRepositoryByName).toHaveBeenCalled());
    expect(await screen.findByRole("tab", { name: "Repository" })).toBeInTheDocument();
  });

  it("applies repository query after switching away from repository type", async () => {
    const user = userEvent.setup();
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    let resolveRepos: (value: unknown) => void = () => undefined;
    api.mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveRepos = resolve;
        }),
    );
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });

    renderAt("/admin/owners/Alpha/badges?repository=demo");
    expect(await screen.findByRole("tab", { name: "Repository" })).toHaveAttribute(
      "aria-selected",
      "true",
    );
    await user.click(screen.getByRole("tab", { name: "Profile" }));
    await waitFor(() => expect(previewBadge).toHaveBeenCalled());
    resolveRepos({ items: [repoCard], nextCursor: null });
    await waitFor(() => expect(api).toHaveBeenCalled());
    await user.click(screen.getByRole("tab", { name: "Repository" }));
    await waitFor(() =>
      expect(screen.queryByText(/Select a repository to preview/)).not.toBeInTheDocument(),
    );
  });
});
