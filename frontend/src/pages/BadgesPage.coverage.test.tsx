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
  getBadge,
  getBadgeEmbedCode,
  getBadgeKitEmbedCode,
  getBadgeClicks,
  updateBadge,
  updateBadgePublication,
  deleteBadge,
  previewBadge,
  copyText,
} = vi.hoisted(() => ({
  api: vi.fn(),
  findOwnerByLogin: vi.fn(),
  findRepositoryByName: vi.fn(),
  listOwnerBadges: vi.fn(),
  createBadge: vi.fn(),
  createBadgeKit: vi.fn(),
  getBadge: vi.fn(),
  getBadgeEmbedCode: vi.fn(),
  getBadgeKitEmbedCode: vi.fn(),
  getBadgeClicks: vi.fn(),
  updateBadge: vi.fn(),
  updateBadgePublication: vi.fn(),
  deleteBadge: vi.fn(),
  previewBadge: vi.fn(),
  copyText: vi.fn(),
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
    getBadge,
    getBadgeEmbedCode,
    getBadgeKitEmbedCode,
    getBadgeClicks,
    updateBadge,
    updateBadgePublication,
    deleteBadge,
    previewBadge,
    copyText,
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

const repoCard2 = { ...repoCard, repositoryId: "11", name: "other", fullName: "Alpha/other" };
const repoCard3 = { ...repoCard, repositoryId: "12", name: "three", fullName: "Alpha/three" };
const repoCard4 = { ...repoCard, repositoryId: "13", name: "four", fullName: "Alpha/four" };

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

function mockOwnerReady(saved: unknown[] = [], repos: unknown[] = [repoCard]) {
  findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
  api.mockImplementation((path: string) => {
    if (String(path).includes("/repositories")) {
      return Promise.resolve({ items: repos, nextCursor: null });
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

describe("BadgesPage coverage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    localStorage.removeItem(BADGES_UI_STORAGE_KEY);
    document.cookie = `${BADGES_UI_COOKIE}=; path=/; max-age=0`;
  });
  it("edits a saved badge, saves changes, cancels, and starts a new badge", async () => {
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
      version: 1,
      loadCount: 0,
      clickCount: 0,
      name: "Profile statistics",
      embedCode: "![abc](https://example/abc.svg)",
      config: { type: "PROFILE" as const, name: "Profile statistics", metrics: ["STARS"] },
    };
    mockOwnerReady([saved]);
    getBadge.mockResolvedValue({ ...saved, version: 1 });
    updateBadge.mockResolvedValue({
      ...saved,
      version: 2,
      name: "Renamed profile",
      embedCode: "![abc-v2](https://example/abc.svg)",
      config: { ...saved.config, name: "Renamed profile" },
    });
    getBadgeEmbedCode.mockResolvedValue({ markdown: "![abc-v2](https://example/abc.svg)" });

    seedConstructorTab("PROFILE");
    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByText(/abc/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Edit" }));
    await waitFor(() => expect(getBadge).toHaveBeenCalledWith(5));
    expect(screen.getByText(/Editing:/)).toBeInTheDocument();

    const nameInput = screen.getByLabelText("Name");
    await user.clear(nameInput);
    await user.type(nameInput, "Renamed profile");
    await user.click(screen.getByRole("button", { name: "Save changes" }));
    await waitFor(() => expect(updateBadge).toHaveBeenCalled());
    expect(await screen.findByText("![abc-v2](https://example/abc.svg)")).toBeInTheDocument();

    await user.clear(nameInput);
    await user.type(nameInput, "Discard me");
    await user.click(screen.getByRole("button", { name: "Cancel" }));
    expect(nameInput).toHaveValue("Renamed profile");

    await user.click(screen.getByRole("button", { name: "New badge" }));
    expect(screen.queryByText(/Editing:/)).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save badge & get Markdown" })).toBeInTheDocument();
  });

  it("maps legacy TOP config on edit and blocks manual over-limit saves", async () => {
    const user = userEvent.setup();
    const saved = {
      id: 8,
      publicId: "top-x",
      ownerId: 1,
      repositoryId: null,
      kitId: null,
      type: "TOP_REPOSITORIES" as const,
      theme: "LIGHT" as const,
      period: "7d" as const,
      published: true,
      version: 1,
      loadCount: 0,
      clickCount: 0,
      name: "Top by contributors",
      embedCode: "![top](https://example/top.svg)",
      config: {
        type: "TOP_REPOSITORIES" as const,
        selectionMode: "MANUAL",
        rankBy: "UNIQUE_CONTRIBUTORS",
        count: 3,
        repositoryIds: [10, 11, 12, 13],
      },
    };
    mockOwnerReady([saved], [repoCard, repoCard2, repoCard3, repoCard4]);
    getBadge.mockResolvedValue(saved);

    renderAt("/admin/owners/Alpha/badges");
    await user.click(await screen.findByRole("button", { name: "Edit" }));
    await waitFor(() => expect(getBadge).toHaveBeenCalled());
    expect(screen.getByRole("button", { name: "Contributors" })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
    expect(screen.getByRole("button", { name: "Save changes" })).toBeDisabled();
    await user.click(screen.getByRole("button", { name: "5" }));
    expect(screen.getByRole("button", { name: "Save changes" })).toBeEnabled();
  });

  it("previews AUTO theme as light and dark, validates empty names, and copies saved markdown", async () => {
    const user = userEvent.setup();
    const saved = {
      id: 6,
      publicId: "copy-me",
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
    copyText.mockResolvedValue(true);
    getBadgeEmbedCode.mockResolvedValue({ markdown: "![copy](https://example/x.svg)" });

    seedConstructorTab("PROFILE");
    renderAt("/admin/owners/Alpha/badges");
    await screen.findByText(/copy-me/);
    await user.click(screen.getByRole("button", { name: "Auto" }));
    expect(screen.getByText(/GitHub README picture markup/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "View as Light" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "View as Dark" })).not.toBeInTheDocument();

    const nameInput = screen.getByLabelText("Name");
    await user.clear(nameInput);
    expect(await screen.findByRole("alert")).toHaveTextContent(/Enter a name/);
    expect(screen.getByRole("button", { name: "Save badge & get Markdown" })).toBeDisabled();

    await user.click(screen.getByRole("button", { name: "Copy Markdown" }));
    await waitFor(() => expect(copyText).toHaveBeenCalled());
    expect(await screen.findByRole("status")).toHaveTextContent("Copied");
  });

  it("retries a failed saved-badge list load", async () => {
    const user = userEvent.setup();
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockResolvedValue({ items: [repoCard], nextCursor: null });
    listOwnerBadges
      .mockRejectedValueOnce(new Error("list blew up"))
      .mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });

    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByText(/list blew up/i)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Retry" }));
    await waitFor(() => expect(listOwnerBadges).toHaveBeenCalledTimes(2));
    expect(screen.queryByText(/list blew up/i)).not.toBeInTheDocument();
  });

  it("confirms badge type switch while editing", async () => {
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
      version: 1,
      loadCount: 0,
      clickCount: 0,
      config: { type: "PROFILE" as const },
    };
    mockOwnerReady([saved]);
    getBadge.mockResolvedValue(saved);
    const confirm = vi.spyOn(window, "confirm");

    seedConstructorTab("PROFILE");
    renderAt("/admin/owners/Alpha/badges");
    await user.click(await screen.findByRole("button", { name: "Edit" }));
    confirm.mockReturnValueOnce(false);
    await user.click(screen.getByRole("tab", { name: "Portfolio growth" }));
    expect(screen.getByRole("tab", { name: "Profile" })).toHaveAttribute("aria-selected", "true");
    confirm.mockReturnValueOnce(true);
    await user.click(screen.getByRole("tab", { name: "Portfolio growth" }));
    expect(screen.getByRole("tab", { name: "Portfolio growth" })).toHaveAttribute(
      "aria-selected",
      "true",
    );
  });

  it("shows forbidden and missing owner errors", async () => {
    const auth = await import("../lib/AuthContext");
    const useAuthSpy = vi.spyOn(auth, "useAuth").mockReturnValue({
      me: {
        authenticated: true,
        userId: "1",
        displayName: "Admin",
        roles: ["USER", "ADMIN"],
        actions: ["MUTATE"],
        loginUrl: "/login",
        logoutUrl: "/logout",
        ownerLogin: "Alpha",
      },
      loading: false,
      refresh: () =>
        Promise.resolve({
          authenticated: true,
          userId: "1",
          displayName: "Admin",
          roles: ["USER", "ADMIN"],
          actions: ["MUTATE"],
          loginUrl: "/login",
          logoutUrl: "/logout",
          ownerLogin: "Alpha",
        }),
      logout: () => Promise.resolve(),
    });
    findOwnerByLogin.mockRejectedValueOnce(new ApiError(403, "Forbidden owner"));
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });
    renderAt("/admin/owners/forbidden/badges");
    expect(await screen.findByRole("alert")).toHaveTextContent("Forbidden owner");
    expect(screen.getByRole("link", { name: "Open my badges" })).toHaveAttribute(
      "href",
      "/admin/owners/Alpha/badges",
    );
    useAuthSpy.mockRestore();
    cleanup();

    findOwnerByLogin.mockResolvedValueOnce(null);
    renderAt("/admin/owners/missing/badges");
    expect(await screen.findByRole("alert")).toHaveTextContent(/was not found/);
  });

  it("covers kit layout labels and kit embed load failures", async () => {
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
    getBadgeKitEmbedCode.mockRejectedValueOnce(new Error("embed down"));

    renderAt("/admin/owners/Alpha/badges");
    await user.click(await screen.findByRole("tab", { name: "Profile kit" }));
    await user.click(screen.getByRole("switch", { name: "Show owner" }));
    await user.click(screen.getByRole("button", { name: "Stack vertically" }));
    await user.click(screen.getByRole("button", { name: "Total stars" }));
    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    expect(await screen.findByRole("status")).toHaveTextContent(/Could not load Markdown/);
    expect(screen.getByText(/One Markdown snippet/)).toBeInTheDocument();
  });

  it("shows portfolio growth tracked-history period caption and show-owner toggle", async () => {
    const user = userEvent.setup();
    mockOwnerReady();
    renderAt("/admin/owners/Alpha/badges");
    await user.click(await screen.findByRole("tab", { name: "Portfolio growth" }));
    await user.click(screen.getByRole("button", { name: "All time" }));
    expect(screen.getByText("Tracked history")).toBeInTheDocument();
    await user.click(screen.getByRole("switch", { name: "Show owner" }));
  });

  it("loads a saved portfolio growth badge with single metric from wire fields", async () => {
    const user = userEvent.setup();
    const saved = {
      id: 21,
      publicId: "pf-views",
      ownerId: 1,
      repositoryId: null,
      kitId: null,
      type: "PORTFOLIO_GROWTH" as const,
      theme: "DARK" as const,
      period: "30d" as const,
      published: true,
      version: 2,
      loadCount: 0,
      clickCount: 0,
      name: "Portfolio views history",
      embedCode: "![p](https://example/p.svg)",
      config: {
        type: "PORTFOLIO_GROWTH" as const,
        portfolioMode: "STARS_GAINED_PER_DAY",
        metrics: ["UNIQUE_CONTRIBUTORS"],
      },
    };
    mockOwnerReady([saved]);
    getBadge.mockResolvedValue(saved);
    seedConstructorTab("PORTFOLIO_GROWTH");
    renderAt("/admin/owners/Alpha/badges");
    await user.click(await screen.findByRole("button", { name: "Edit" }));
    await waitFor(() => expect(getBadge).toHaveBeenCalled());
    expect(screen.getByRole("button", { name: "Contributors" })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
    expect(screen.getByRole("button", { name: "Stars" })).toHaveAttribute("aria-pressed", "false");
    expect(screen.getByRole("button", { name: "Gained per day" })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
    await user.click(screen.getByRole("button", { name: "Views" }));
    expect(screen.getByRole("button", { name: "Views" })).toHaveAttribute("aria-pressed", "true");
    expect(screen.getByRole("button", { name: "Contributors" })).toHaveAttribute(
      "aria-pressed",
      "false",
    );
  });

  it("runs toast cleanup timers after save and copy", async () => {
    const originalSetTimeout = window.setTimeout.bind(window);
    const setTimeoutSpy = vi.spyOn(window, "setTimeout").mockImplementation((handler, timeout) => {
      if (timeout === 2500 || timeout === 2000) {
        if (typeof handler === "function") {
          (handler as () => void)();
        }
        return 0;
      }
      return originalSetTimeout(handler, timeout);
    });
    const user = userEvent.setup();
    mockOwnerReady();
    createBadge.mockResolvedValue({
      id: 12,
      publicId: "toast",
      ownerId: 1,
      repositoryId: null,
      kitId: null,
      type: "PROFILE" as const,
      theme: "LIGHT" as const,
      period: "30d" as const,
      published: true,
      version: 1,
      loadCount: 0,
      clickCount: 0,
      config: { type: "PROFILE" as const },
    });
    getBadgeEmbedCode.mockResolvedValue({ markdown: "![x](y)" });
    copyText.mockResolvedValue(true);
    listOwnerBadges.mockResolvedValue({
      items: [
        {
          id: 12,
          publicId: "toast",
          ownerId: 1,
          repositoryId: null,
          kitId: null,
          type: "PROFILE" as const,
          theme: "LIGHT" as const,
          period: "30d" as const,
          published: true,
          version: 1,
          embedCode: "![inline](y)",
          config: { type: "PROFILE" as const },
        },
      ],
      nextCursor: null,
    });

    renderAt("/admin/owners/Alpha/badges");
    await screen.findByRole("tab", { name: "Profile" });
    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    await waitFor(() => expect(createBadge).toHaveBeenCalled());
    setTimeoutSpy.mockRestore();
    cleanup();

    mockOwnerReady([
      {
        id: 12,
        publicId: "toast",
        ownerId: 1,
        repositoryId: null,
        kitId: null,
        type: "PROFILE" as const,
        theme: "LIGHT" as const,
        period: "30d" as const,
        published: true,
        version: 1,
        embedCode: "![inline](y)",
        config: { type: "PROFILE" as const },
      },
    ]);
    const copyTimerSpy = vi.spyOn(window, "setTimeout").mockImplementation((handler, timeout) => {
      if (timeout === 2000) {
        if (typeof handler === "function") {
          (handler as () => void)();
        }
        return 0;
      }
      return originalSetTimeout(handler, timeout);
    });
    copyText.mockResolvedValue(true);
    seedConstructorTab("PROFILE");
    renderAt("/admin/owners/Alpha/badges");
    await user.click(await screen.findByRole("button", { name: "Copy Markdown" }));
    await waitFor(() => expect(copyText).toHaveBeenCalledWith("![inline](y)"));
    copyTimerSpy.mockRestore();
  });

  it("deletes an edited badge and merges a repository found by name", async () => {
    const user = userEvent.setup();
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockResolvedValue({ items: [], nextCursor: null });
    findRepositoryByName.mockResolvedValue(repoCard);
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });
    getBadge.mockResolvedValue({
      id: 5,
      publicId: "abc",
      ownerId: 1,
      type: "PROFILE" as const,
      theme: "LIGHT" as const,
      period: "30d" as const,
      published: true,
      version: 1,
      config: { type: "PROFILE" as const },
    });
    deleteBadge.mockResolvedValue(undefined);
    vi.spyOn(window, "confirm").mockReturnValue(true);

    renderAt("/admin/owners/Alpha/badges?repository=demo");
    await waitFor(() => expect(findRepositoryByName).toHaveBeenCalled());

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
      version: 1,
      loadCount: 0,
      clickCount: 0,
      config: { type: "PROFILE" as const },
    };
    cleanup();
    mockOwnerReady([saved]);
    getBadge.mockResolvedValue(saved);
    seedConstructorTab("PROFILE");
    renderAt("/admin/owners/Alpha/badges");
    await user.click(await screen.findByRole("button", { name: "Edit" }));
    await user.click(screen.getByRole("button", { name: /More actions for/ }));
    await user.click(screen.getByRole("button", { name: "Delete" }));
    await waitFor(() => expect(deleteBadge).toHaveBeenCalledWith(5));
    expect(screen.queryByText(/Editing:/)).not.toBeInTheDocument();
  });

  it("disables save for manual top selection with no repositories", async () => {
    const user = userEvent.setup();
    mockOwnerReady([], [repoCard, repoCard2]);
    renderAt("/admin/owners/Alpha/badges");
    await user.click(await screen.findByRole("tab", { name: "Top repositories" }));
    await user.click(screen.getByRole("button", { name: "Choose repositories" }));
    await user.click(screen.getByLabelText("Include demo"));
    await user.click(screen.getByLabelText("Include demo"));
    expect(screen.getByRole("button", { name: "Save badge & get Markdown" })).toBeDisabled();
  });

  it("copies inline embedCode without fetching markdown", async () => {
    const user = userEvent.setup();
    mockOwnerReady([
      {
        id: 21,
        publicId: "inline",
        ownerId: 1,
        repositoryId: null,
        kitId: null,
        type: "TOP_REPOSITORIES" as const,
        theme: "LIGHT" as const,
        period: "30d" as const,
        published: true,
        version: 0,
        name: "Top list",
        embedCode: "![inline](https://example/inline.svg)",
        config: {
          type: "TOP_REPOSITORIES" as const,
          ranking: "VISITORS",
          selection: "AUTO",
        },
      },
    ]);
    copyText.mockResolvedValue(true);
    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByText(/VISITORS/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Copy Markdown" }));
    await waitFor(() =>
      expect(copyText).toHaveBeenCalledWith("![inline](https://example/inline.svg)"),
    );
    expect(getBadgeEmbedCode).not.toHaveBeenCalled();
  });

  it("falls back to embedCode on save when markdown fetch fails", async () => {
    const user = userEvent.setup();
    mockOwnerReady();
    createBadge.mockResolvedValue({
      id: 20,
      publicId: "fallback",
      ownerId: 1,
      repositoryId: null,
      kitId: null,
      type: "PROFILE" as const,
      theme: "LIGHT" as const,
      period: "30d" as const,
      published: true,
      version: 1,
      loadCount: 0,
      clickCount: 0,
      embedCode: "![fallback](https://example/fb.svg)",
      config: { type: "PROFILE" as const },
    });
    getBadgeEmbedCode.mockRejectedValueOnce(new Error("no markdown"));

    renderAt("/admin/owners/Alpha/badges");
    await user.click(await screen.findByRole("tab", { name: "Profile" }));
    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    expect(await screen.findByText("![fallback](https://example/fb.svg)")).toBeInTheDocument();
    expect(await screen.findByRole("status")).toHaveTextContent(/Could not load Markdown/);
  });

  it("cancels in-flight repository loads on unmount", async () => {
    let resolveRepos: (value: unknown) => void = () => undefined;
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveRepos = resolve;
        }),
    );
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });
    const { unmount } = renderAt("/admin/owners/Alpha/badges");
    await screen.findByRole("tab", { name: "Profile" });
    unmount();
    resolveRepos({ items: [repoCard], nextCursor: null });
  });

  it("ignores saved-list results after unmount and surfaces list failures", async () => {
    let resolveList: (value: unknown) => void = () => undefined;
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockResolvedValue({ items: [repoCard], nextCursor: null });
    listOwnerBadges.mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveList = resolve;
        }),
    );
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });
    const { unmount } = renderAt("/admin/owners/Alpha/badges");
    await screen.findByRole("tab", { name: "Profile" });
    unmount();
    resolveList({ items: [], nextCursor: null });

    listOwnerBadges.mockRejectedValueOnce(new Error("saved list down"));
    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByText("saved list down")).toBeInTheDocument();
  });

  it("retries preview errors and reports copy failures", async () => {
    const user = userEvent.setup();
    const saved = {
      id: 6,
      publicId: "copy-err",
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
      embedCode: null as string | null,
      config: { type: "PROFILE" as const },
    };
    mockOwnerReady([saved]);
    createBadge.mockResolvedValue(saved);
    getBadgeEmbedCode.mockResolvedValue({ markdown: "![saved](x)" });
    previewBadge.mockRejectedValueOnce(new Error("preview down"));

    seedConstructorTab("PROFILE");
    renderAt("/admin/owners/Alpha/badges");
    await waitFor(() => expect(previewBadge).toHaveBeenCalled());
    await user.click(await screen.findByRole("button", { name: "Retry" }));
    getBadgeEmbedCode.mockRejectedValueOnce(new Error("no markdown"));
    await user.click(screen.getByRole("button", { name: "Copy Markdown" }));
    expect(await screen.findByText("no markdown")).toBeInTheDocument();
  });

  it("surfaces edit, copy, and update errors and paginates repositories", async () => {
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
      version: 1,
      loadCount: 0,
      clickCount: 0,
      embedCode: null as string | null,
      config: { type: "PROFILE" as const },
    };
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api
      .mockResolvedValueOnce({
        items: [repoCard],
        nextCursor: "page-2",
      })
      .mockResolvedValueOnce({
        items: [repoCard2],
        nextCursor: null,
      });
    listOwnerBadges.mockResolvedValue({ items: [saved], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });
    getBadge.mockRejectedValueOnce(new Error("load edit failed"));
    copyText.mockResolvedValue(false);
    getBadgeEmbedCode.mockRejectedValueOnce(new Error("no embed"));
    updateBadge.mockResolvedValue({ ...saved, version: 2, embedCode: "![fallback](x)" });
    getBadgeEmbedCode.mockRejectedValueOnce(new Error("still no embed"));

    seedConstructorTab("PROFILE");
    renderAt("/admin/owners/Alpha/badges");
    await waitFor(() => expect(api).toHaveBeenCalledTimes(2));
    await user.click(await screen.findByRole("button", { name: "Edit" }));
    expect(await screen.findByText("load edit failed")).toBeInTheDocument();
    cleanup();

    mockOwnerReady([{ ...saved, embedCode: "![abc](x)" }]);
    seedConstructorTab("PROFILE");
    renderAt("/admin/owners/Alpha/badges");
    await user.click(await screen.findByRole("button", { name: "Copy Markdown" }));
    expect(await screen.findByRole("status")).toHaveTextContent("Could not copy");
    cleanup();

    mockOwnerReady([saved]);
    getBadge.mockResolvedValue(saved);
    seedConstructorTab("PROFILE");
    renderAt("/admin/owners/Alpha/badges");
    await user.click(await screen.findByRole("button", { name: "Edit" }));
    await user.click(screen.getByRole("button", { name: "Save changes" }));
    await waitFor(() => expect(updateBadge).toHaveBeenCalled());
    expect(await screen.findByRole("status")).toHaveTextContent(/Could not load Markdown/);
    expect(screen.getByText("![fallback](x)")).toBeInTheDocument();
  });
});
