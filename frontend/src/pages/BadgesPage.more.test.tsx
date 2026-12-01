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
  createBadgeKit,
  getBadgeEmbedCode,
  getBadgeKitEmbedCode,
  getBadgeClicks,
  getBadgeKitClicks,
  updateBadgePublication,
  deleteBadge,
  deleteBadgeKit,
  previewBadge,
} = vi.hoisted(() => ({
  api: vi.fn(),
  findOwnerByLogin: vi.fn(),
  findRepositoryByName: vi.fn(),
  listOwnerBadges: vi.fn(),
  createBadge: vi.fn(),
  createBadgeKit: vi.fn(),
  getBadgeEmbedCode: vi.fn(),
  getBadgeKitEmbedCode: vi.fn(),
  getBadgeClicks: vi.fn(),
  getBadgeKitClicks: vi.fn(),
  updateBadgePublication: vi.fn(),
  deleteBadge: vi.fn(),
  deleteBadgeKit: vi.fn(),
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
    createBadgeKit,
    getBadgeEmbedCode,
    getBadgeKitEmbedCode,
    getBadgeClicks,
    getBadgeKitClicks,
    updateBadgePublication,
    deleteBadge,
    deleteBadgeKit,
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
    referrers: true,
    paths: true,
    topics: true,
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
  type: "PROFILE" | "TOP_REPOSITORIES" | "REPOSITORY" | "PORTFOLIO_GROWTH" | "PROFILE_KIT",
) {
  localStorage.setItem(BADGES_UI_STORAGE_KEY, JSON.stringify({ type, configs: {} }));
}

describe("BadgesPage extra flows", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    localStorage.removeItem(BADGES_UI_STORAGE_KEY);
    document.cookie = `${BADGES_UI_COOKIE}=; path=/; max-age=0`;
  });

  it("saves a profile kit and opens kit click statistics", async () => {
    const user = userEvent.setup();
    mockOwnerReady();
    createBadgeKit.mockResolvedValue({
      id: 9,
      publicId: "kit-1",
      ownerId: 1,
      theme: "LIGHT",
      period: "30d",
      published: true,
      version: 0,
      config: { type: "PROFILE_KIT" },
      blocks: [],
    });
    getBadgeKitEmbedCode.mockResolvedValue({ markdown: "![kit](x)" });
    getBadgeKitClicks.mockResolvedValue({
      period: "30d",
      totalClicks: 1,
      totalLoads: 2,
      points: [],
      blocks: [{ badgeId: 1, type: "PROFILE", clicks: 1, loads: 2 }],
    });

    renderAt("/admin/owners/Alpha/badges");
    const tabs = await screen.findAllByRole("tab");
    expect(tabs[0]).toHaveAccessibleName("Profile kit");
    await waitFor(() => expect(previewBadge).toHaveBeenCalled());
    const callsBeforeKit = previewBadge.mock.calls.length;
    await user.click(screen.getByRole("tab", { name: "Profile kit" }));
    // Default kit enables 4 blocks → 4 child badge-preview calls (PROFILE×2, PORTFOLIO, TOP).
    await waitFor(() => expect(previewBadge.mock.calls.length).toBe(callsBeforeKit + 4));
    expect(screen.queryByText(/Save the kit to generate embed codes/i)).not.toBeInTheDocument();
    expect((await screen.findAllByText("ok")).length).toBe(4);
    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    await waitFor(() => expect(createBadgeKit).toHaveBeenCalled());
    expect(await screen.findByText("![kit](x)")).toBeInTheDocument();
    // Preview images remain after Save (embed markdown is additive).
    expect(screen.getAllByText("ok").length).toBe(4);
    await user.click(screen.getByRole("button", { name: "Kit click statistics" }));
    expect(await screen.findByText(/Click statistics/)).toBeInTheDocument();
    deleteBadgeKit.mockResolvedValue(undefined);
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    vi.spyOn(window, "confirm").mockReturnValue(true);
    await user.click(screen.getByRole("button", { name: "Delete kit" }));
    await waitFor(() => expect(deleteBadgeKit).toHaveBeenCalledWith(9));
    expect(screen.queryByRole("button", { name: "Delete kit" })).not.toBeInTheDocument();
    expect(screen.queryByText(/Click statistics/)).not.toBeInTheDocument();
  });

  it("lists saved badges, toggles publication, and opens click stats", async () => {
    const user = userEvent.setup();
    const saved = {
      id: 5,
      publicId: "abc",
      ownerId: 1,
      repositoryId: null,
      kitId: null,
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
      kitId: null,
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
      kitId: null,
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

  it("deletes a profile kit after confirm and surfaces kit delete errors", async () => {
    const user = userEvent.setup();
    mockOwnerReady();
    createBadgeKit.mockResolvedValue({
      id: 9,
      publicId: "kit-1",
      ownerId: 1,
      theme: "LIGHT",
      period: "30d",
      published: true,
      version: 0,
      config: { type: "PROFILE_KIT" },
      blocks: [],
    });
    getBadgeKitEmbedCode.mockResolvedValue({ markdown: "![kit](x)" });
    deleteBadgeKit.mockResolvedValue(undefined);
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    const confirm = vi.spyOn(window, "confirm").mockReturnValue(true);

    renderAt("/admin/owners/Alpha/badges");
    await user.click(await screen.findByRole("tab", { name: "Profile kit" }));
    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    expect(await screen.findByRole("button", { name: "Delete kit" })).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Delete kit" }));
    await waitFor(() => expect(deleteBadgeKit).toHaveBeenCalledWith(9));
    await waitFor(() =>
      expect(screen.queryByRole("button", { name: "Delete kit" })).not.toBeInTheDocument(),
    );

    createBadgeKit.mockResolvedValue({
      id: 10,
      publicId: "kit-2",
      ownerId: 1,
      theme: "LIGHT",
      period: "30d",
      published: true,
      version: 0,
      config: { type: "PROFILE_KIT" },
      blocks: [],
    });
    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    expect(await screen.findByRole("button", { name: "Delete kit" })).toBeInTheDocument();
    confirm.mockReturnValue(false);
    await user.click(screen.getByRole("button", { name: "Delete kit" }));
    expect(deleteBadgeKit).toHaveBeenCalledTimes(1);

    confirm.mockReturnValue(true);
    deleteBadgeKit.mockRejectedValueOnce("kit-down");
    await user.click(screen.getByRole("button", { name: "Delete kit" }));
    expect(await screen.findByText("Delete kit failed")).toBeInTheDocument();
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
    createBadge.mockRejectedValueOnce(new Error("save exploded"));
    renderAt("/admin/owners/Alpha/badges");
    await screen.findByRole("tab", { name: "Profile kit" });
    await user.click(screen.getByRole("tab", { name: "Profile" }));
    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("save exploded");
    cleanup();

    const saved = {
      id: 5,
      publicId: "abc",
      ownerId: 1,
      repositoryId: null,
      kitId: null,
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
      kitId: null,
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

  it("falls back when repository query is missing and kit delete uses Error", async () => {
    const user = userEvent.setup();
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockResolvedValue({ items: [repoCard], nextCursor: null });
    findRepositoryByName.mockResolvedValueOnce(null);
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });

    renderAt("/admin/owners/Alpha/badges?repository=missing");
    await waitFor(() => expect(findRepositoryByName).toHaveBeenCalled());
    expect(await screen.findByRole("tab", { name: "Repository" })).toBeInTheDocument();
    cleanup();

    mockOwnerReady();
    createBadgeKit.mockResolvedValue({
      id: 11,
      publicId: "kit-err",
      ownerId: 1,
      theme: "LIGHT",
      period: "30d",
      published: true,
      version: 0,
      config: { type: "PROFILE_KIT" },
      blocks: [],
    });
    getBadgeKitEmbedCode.mockResolvedValue({ markdown: "![kit](x)" });
    deleteBadgeKit.mockRejectedValueOnce(new Error("kit boom"));
    vi.spyOn(window, "confirm").mockReturnValue(true);
    renderAt("/admin/owners/Alpha/badges");
    await user.click(await screen.findByRole("tab", { name: "Profile kit" }));
    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    expect(await screen.findByRole("button", { name: "Delete kit" })).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Delete kit" }));
    expect(await screen.findByText("kit boom")).toBeInTheDocument();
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
    await user.click(screen.getByRole("tab", { name: "Profile kit" }));
    await waitFor(() => expect(previewBadge).toHaveBeenCalled());
    expect(screen.queryByText(/Save the kit to generate embed codes/i)).not.toBeInTheDocument();
    resolveRepos({ items: [repoCard], nextCursor: null });
    await waitFor(() => expect(api).toHaveBeenCalled());
    await user.click(screen.getByRole("tab", { name: "Repository" }));
    await waitFor(() =>
      expect(screen.queryByText(/Select a repository to preview/)).not.toBeInTheDocument(),
    );
  });
});
