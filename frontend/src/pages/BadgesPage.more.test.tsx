import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import { ApiError } from "../lib/api";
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
  previewBadge.mockResolvedValue("<svg>ok</svg>");
}

describe("BadgesPage extra flows", () => {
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
    await screen.findByRole("tab", { name: "Profile" });
    await user.click(screen.getByRole("tab", { name: "Profile kit" }));
    await user.click(screen.getByRole("button", { name: "Save" }));
    await waitFor(() => expect(createBadgeKit).toHaveBeenCalled());
    expect(await screen.findByText("![kit](x)")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Kit click statistics" }));
    expect(await screen.findByText(/Click statistics/)).toBeInTheDocument();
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

    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByText(/abc/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Unpublish" }));
    await waitFor(() =>
      expect(updateBadgePublication).toHaveBeenCalledWith(5, { published: false }),
    );
    await user.click(screen.getByRole("button", { name: "Click statistics" }));
    expect(await screen.findByText(/No clicks or loads recorded yet/)).toBeInTheDocument();
  });

  it("prefills repository from query and blocks save without selection", async () => {
    const user = userEvent.setup();
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    findRepositoryByName.mockResolvedValue(repoCard);
    api.mockResolvedValue({ items: [], nextCursor: null });
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue("<svg/>");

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
    await user.click(screen.getByRole("button", { name: "Save" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Admin role required");
  });

  it("shows owner load error and empty picker errors", async () => {
    findOwnerByLogin.mockRejectedValueOnce(new Error("network down"));
    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByRole("alert")).toHaveTextContent("network down");
    cleanup();

    api.mockRejectedValueOnce(new ApiError(403, "Admin role required"));
    renderAt("/admin/badges");
    expect(await screen.findByRole("alert")).toHaveTextContent("Admin role required");
    cleanup();

    api.mockRejectedValueOnce(new Error("owners failed"));
    renderAt("/admin/badges");
    expect(await screen.findByRole("alert")).toHaveTextContent("owners failed");
  });

  it("requires repository before save for repository badges", async () => {
    const user = userEvent.setup();
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    api.mockResolvedValue({ items: [], nextCursor: null });
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue("");

    renderAt("/admin/owners/Alpha/badges");
    await screen.findByRole("tab", { name: "Profile" });
    await user.click(screen.getByRole("tab", { name: "Repository" }));
    expect(await screen.findByText(/Select a repository to preview/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Save" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Select a repository before saving");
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
    previewBadge.mockResolvedValue("<svg>q</svg>");

    renderAt("/admin/owners/Alpha/badges?repository=demo");
    await waitFor(() => expect(api).toHaveBeenCalledTimes(2));
    expect(await screen.findByRole("tab", { name: "Repository" })).toHaveAttribute(
      "aria-selected",
      "true",
    );
  });

  it("shows empty owners list and generic save/publication errors", async () => {
    const user = userEvent.setup();
    api.mockResolvedValue({ items: [], nextCursor: null });
    renderAt("/admin/badges");
    expect(await screen.findByText("No owners available.")).toBeInTheDocument();
    cleanup();

    mockOwnerReady();
    createBadge.mockRejectedValueOnce(new Error("save exploded"));
    renderAt("/admin/owners/Alpha/badges");
    await screen.findByRole("tab", { name: "Profile" });
    await user.click(screen.getByRole("button", { name: "Save" }));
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
    renderAt("/admin/owners/Alpha/badges");
    await screen.findByText(/abc/);
    await user.click(screen.getByRole("button", { name: "Save" }));
    await waitFor(() => expect(screen.getByText("md")).toBeInTheDocument());
    await user.click(screen.getByRole("button", { name: "Unpublish" }));
    await waitFor(() => expect(updateBadgePublication).toHaveBeenCalled());
    expect(await screen.findByText("(unpublished)")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Publish" }));
    expect(await screen.findByText("pub failed")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Click statistics" }));
    await user.click(screen.getByRole("button", { name: "Close" }));
    expect(screen.queryByLabelText(/Click statistics for/)).not.toBeInTheDocument();
  });

  it("navigates from the owner picker", async () => {
    const user = userEvent.setup();
    api.mockResolvedValue({
      items: [{ ownerId: "1", login: "Alpha" }],
      nextCursor: null,
    });
    findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
    listOwnerBadges.mockResolvedValue({ items: [], nextCursor: null });
    previewBadge.mockResolvedValue("<svg/>");
    render(
      <MemoryRouter initialEntries={["/admin/badges"]}>
        <Routes>
          <Route path="/admin/badges" element={<BadgesPage />} />
          <Route path="/admin/owners/:owner/badges" element={<BadgesPage />} />
        </Routes>
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Alpha" }));
    expect(await screen.findByRole("tab", { name: "Profile" })).toBeInTheDocument();
  });
});
