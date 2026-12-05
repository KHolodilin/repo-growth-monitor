import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../lib/api";
import { BADGES_UI_COOKIE, BADGES_UI_STORAGE_KEY } from "../lib/badges/prefs";
import { BadgesPage } from "./BadgesPage";

const {
  api,
  apiSvg,
  findOwnerByLogin,
  findRepositoryByName,
  listOwnerBadges,
  createBadge,
  getBadgeEmbedCode,
  getBadgeClicks,
  updateBadgePublication,
  previewBadge,
} = vi.hoisted(() => ({
  api: vi.fn(),
  apiSvg: vi.fn(),
  findOwnerByLogin: vi.fn(),
  findRepositoryByName: vi.fn(),
  listOwnerBadges: vi.fn(),
  createBadge: vi.fn(),
  getBadgeEmbedCode: vi.fn(),
  getBadgeClicks: vi.fn(),
  updateBadgePublication: vi.fn(),
  previewBadge: vi.fn(),
}));

vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/api")>();
  return { ...actual, api, apiSvg };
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
    previewBadge,
  };
});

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

describe("BadgesPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    localStorage.removeItem(BADGES_UI_STORAGE_KEY);
    document.cookie = `${BADGES_UI_COOKIE}=; path=/; max-age=0`;
  });

  it("redirects bare /admin/badges to the signed-in admin owner", async () => {
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockResolvedValue({ items: [], nextCursor: null });
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });
    renderAt("/admin/badges");
    expect(await screen.findByRole("tab", { name: "Profile" })).toBeInTheDocument();
    cleanup();
  });

  it("places the divider between breadcrumbs and type tabs, not under the tabs", async () => {
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockResolvedValue({ items: [], nextCursor: null });
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });

    renderAt("/admin/owners/Alpha/badges");
    const tabs = await screen.findByRole("tablist", { name: "Badge type" });
    const details = screen.getByLabelText("Badge details");
    const crumbDivider = tabs.previousElementSibling;

    expect(tabs.parentElement?.className).toMatch(/\bspace-y-4\b/);
    expect(crumbDivider?.className).toMatch(/\bborder-b\b/);
    expect(crumbDivider?.className).toMatch(/\bpb-3\b/);
    expect(crumbDivider?.querySelector('[aria-label="Breadcrumb"]')).not.toBeNull();
    expect(tabs.parentElement?.className).not.toMatch(/\bborder-b\b/);
    expect(details.closest(".mt-6")).not.toBeNull();
    expect(tabs.compareDocumentPosition(details) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it("keeps a plain owner crumb when only one owner is manageable", async () => {
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockImplementation((path: string) => {
      if (String(path).includes("/api/v1/me/admin-owners")) {
        return Promise.resolve([
          { id: 1, login: "Alpha", type: "USER", canManageGitHubAccess: true },
        ]);
      }
      return Promise.resolve({ items: [], nextCursor: null });
    });
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });
    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByRole("tab", { name: "Profile" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Switch owner" })).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Alpha" })).toHaveAttribute("href", "/Alpha");
  });

  it("puts Switch owner on the Badges breadcrumb when multiple owners are manageable", async () => {
    const user = userEvent.setup();
    findOwnerByLogin.mockImplementation((login: string) =>
      Promise.resolve({ ownerId: login === "orbit" ? "2" : "1", login }),
    );
    api.mockImplementation((path: string) => {
      if (String(path).includes("/api/v1/me/admin-owners")) {
        return Promise.resolve([
          { id: 1, login: "Alpha", type: "USER", canManageGitHubAccess: true },
          { id: 2, login: "orbit", type: "USER", canManageGitHubAccess: true },
        ]);
      }
      return Promise.resolve({ items: [], nextCursor: null });
    });
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });
    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByRole("button", { name: "Switch owner" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Alpha" })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Switch owner" }));
    expect(screen.getByRole("option", { name: /orbit/i })).toBeInTheDocument();
    await user.click(screen.getByRole("option", { name: /orbit/i }));
    expect(await screen.findByRole("button", { name: "Switch owner" })).toHaveTextContent("orbit");
  });

  it("keeps Badges flush on the page background without a gray plate", async () => {
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockResolvedValue({ items: [], nextCursor: null });
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({ markup: "<svg/>", contentType: "image/svg+xml" });

    const { container } = renderAt("/admin/owners/Alpha/badges");
    await screen.findByRole("tablist", { name: "Badge type" });

    expect(container.innerHTML).not.toMatch(/f4f5f7/);
    expect(container.querySelector('[class*="bg-[#f4f5f7]"]')).toBeNull();
    const root = container.firstElementChild;
    expect(root?.className ?? "").not.toMatch(/bg-\[#f4f5f7\]/);
    expect(root?.className ?? "").not.toMatch(/-mx-4/);
    expect(root?.className ?? "").not.toMatch(/rounded-xl/);
  });

  it("loads owner constructor, previews, and saves", async () => {
    const user = userEvent.setup();
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockImplementation((path: string) => {
      if (String(path).includes("/repositories")) {
        return Promise.resolve({
          items: [
            {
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
            },
          ],
          nextCursor: null,
        });
      }
      return Promise.resolve({ items: [], nextCursor: null });
    });
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue({
      markup: "<svg><text>preview</text></svg>",
      contentType: "image/svg+xml",
    });
    createBadge.mockResolvedValue({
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
    });
    getBadgeEmbedCode.mockResolvedValue({
      markdown: "![Profile](https://example/abc.svg)",
    });

    renderAt("/admin/owners/Alpha/badges");
    expect(
      screen.queryByRole("heading", { name: "Create a README badge" }),
    ).not.toBeInTheDocument();
    expect(
      screen.queryByText("A live image of your repository portfolio."),
    ).not.toBeInTheDocument();
    expect(await screen.findByRole("tab", { name: "Top repositories" })).toHaveAttribute(
      "aria-selected",
      "true",
    );
    expect(screen.queryByRole("tab", { name: "View counter" })).not.toBeInTheDocument();
    expect(screen.getByRole("navigation", { name: "Breadcrumb" })).toHaveTextContent(
      /Home\s*›\s*Alpha\s*›\s*Badges/,
    );
    expect(screen.getByText("Actual size · 360 px")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Desktop" })).not.toBeInTheDocument();
    await user.click(screen.getByRole("tab", { name: "Profile" }));
    await waitFor(() => expect(previewBadge).toHaveBeenCalled());
    expect(await screen.findByText("preview")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    await waitFor(() => expect(createBadge).toHaveBeenCalled());
    expect(await screen.findByText(/!\[Profile\]/)).toBeInTheDocument();
  });

  it("shows forbidden and missing owner states", async () => {
    findOwnerByLogin.mockRejectedValueOnce(new ApiError(403, "Admin role required"));
    renderAt("/admin/owners/Secret/badges");
    expect(await screen.findByRole("alert")).toHaveTextContent("Admin role required");
    cleanup();

    findOwnerByLogin.mockResolvedValueOnce(null);
    renderAt("/admin/owners/Missing/badges");
    expect(await screen.findByRole("alert")).toHaveTextContent("was not found");
  });

  it("never shows an empty owner error banner", async () => {
    findOwnerByLogin.mockRejectedValueOnce(new ApiError(500, "   "));
    renderAt("/admin/owners/northstar/badges");
    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent("Failed to load owner");
    expect(alert.textContent?.trim()).not.toBe("");
    cleanup();

    findOwnerByLogin.mockRejectedValueOnce(new ApiError(403, ""));
    renderAt("/admin/owners/Secret/badges");
    expect(await screen.findByRole("alert")).toHaveTextContent("Admin role required");
  });

  it("ignores stale preview responses", async () => {
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockResolvedValue({ items: [], nextCursor: null });
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });

    let resolveFirst: (value: { markup: string; contentType: string }) => void = () => undefined;
    previewBadge
      .mockImplementationOnce(
        () =>
          new Promise<{ markup: string; contentType: string }>((resolve) => {
            resolveFirst = resolve;
          }),
      )
      .mockResolvedValueOnce({ markup: "<svg>second</svg>", contentType: "image/svg+xml" });

    const user = userEvent.setup();
    renderAt("/admin/owners/Alpha/badges");
    await waitFor(() => expect(previewBadge).toHaveBeenCalledTimes(1));
    await user.click(screen.getByRole("tab", { name: "Portfolio growth" }));
    await waitFor(() => expect(previewBadge).toHaveBeenCalledTimes(2));
    resolveFirst({ markup: "<svg>first-stale</svg>", contentType: "image/svg+xml" });
    await waitFor(() => expect(screen.getByText("second")).toBeInTheDocument());
    expect(screen.queryByText("first-stale")).not.toBeInTheDocument();
  });
});
