import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { BADGES_UI_COOKIE, BADGES_UI_STORAGE_KEY } from "../lib/badges/prefs";
import { BadgesPage } from "./BadgesPage";

const {
  api,
  findOwnerByLogin,
  findRepositoryByName,
  listOwnerBadges,
  createBadge,
  updateBadge,
  getBadge,
  getBadgeEmbedCode,
  previewBadge,
} = vi.hoisted(() => ({
  api: vi.fn(),
  findOwnerByLogin: vi.fn(),
  findRepositoryByName: vi.fn(),
  listOwnerBadges: vi.fn(),
  createBadge: vi.fn(),
  updateBadge: vi.fn(),
  getBadge: vi.fn(),
  getBadgeEmbedCode: vi.fn(),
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
    updateBadge,
    getBadge,
    getBadgeEmbedCode,
    previewBadge,
  };
});

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/admin/owners/:owner/badges" element={<BadgesPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

const savedLanguages = {
  id: 7,
  publicId: "langs1",
  ownerId: 1,
  repositoryId: null,
  name: "My languages",
  type: "MOST_USED_LANGUAGES" as const,
  theme: "LIGHT" as const,
  period: "30d" as const,
  published: true,
  version: 2,
  loadCount: 0,
  clickCount: 0,
  config: { type: "MOST_USED_LANGUAGES", count: 5, showOwner: false },
};

function mockOwnerReady(saved: unknown[] = []) {
  findOwnerByLogin.mockResolvedValue({ ownerId: "1", login: "Alpha" });
  api.mockResolvedValue({ items: [], nextCursor: null });
  listOwnerBadges.mockResolvedValue({ items: saved, nextCursor: null });
  previewBadge.mockResolvedValue({ markup: "<svg>langs</svg>", contentType: "image/svg+xml" });
}

describe("BadgesPage Languages tab", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    localStorage.removeItem(BADGES_UI_STORAGE_KEY);
    document.cookie = `${BADGES_UI_COOKIE}=; path=/; max-age=0`;
  });

  it("opens Languages as the last tab, saves a Top 5 badge and shows Markdown", async () => {
    const user = userEvent.setup();
    mockOwnerReady();
    createBadge.mockResolvedValue({ ...savedLanguages, config: savedLanguages.config });
    getBadgeEmbedCode.mockResolvedValue({
      markdown:
        "[![Most used languages](https://x/api/v1/badges/langs1/image.svg)](https://x/go/langs1)",
    });

    renderAt("/admin/owners/Alpha/badges");
    const tabs = await screen.findAllByRole("tab");
    expect(tabs.at(-1)).toHaveTextContent("Languages");
    await user.click(screen.getByRole("tab", { name: "Languages" }));

    expect(screen.getByLabelText("Name")).toHaveValue("Most used languages");
    expect(screen.getByRole("group", { name: "Top count" })).toBeInTheDocument();
    expect(screen.queryByRole("group", { name: "Period" })).not.toBeInTheDocument();
    expect(screen.getByText("Save your badge to generate Markdown.")).toBeInTheDocument();
    expect(
      screen.getByText("One SVG image. Language shares update after collection."),
    ).toBeInTheDocument();
    await waitFor(() => expect(previewBadge).toHaveBeenCalled());
    expect(previewBadge.mock.calls.at(-1)?.[1]).toMatchObject({
      type: "MOST_USED_LANGUAGES",
      count: 3,
    });

    await user.click(screen.getByRole("button", { name: "5" }));
    await user.click(screen.getByRole("button", { name: "Save badge & get Markdown" }));
    await waitFor(() => expect(createBadge).toHaveBeenCalled());
    const [ownerId, body] = createBadge.mock.calls[0] as [string, { config: object }];
    expect(ownerId).toBe("1");
    expect(body.config).toMatchObject({ type: "MOST_USED_LANGUAGES", count: 5, showOwner: true });
    expect(await screen.findByText(/Most used languages\]\(https/)).toBeInTheDocument();
  });

  it("edits a saved Languages badge keeping its stable identity and normalising the count", async () => {
    const user = userEvent.setup();
    localStorage.setItem(
      BADGES_UI_STORAGE_KEY,
      JSON.stringify({ type: "MOST_USED_LANGUAGES", configs: {} }),
    );
    mockOwnerReady([savedLanguages]);
    getBadge.mockResolvedValue(savedLanguages);
    updateBadge.mockResolvedValue({
      ...savedLanguages,
      version: 3,
      config: { type: "MOST_USED_LANGUAGES", count: 10, showOwner: false },
    });
    getBadgeEmbedCode.mockResolvedValue({ markdown: "![Most used languages](https://x/langs1)" });

    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByText(/langs1/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /More actions for/ }));
    await user.click(screen.getByRole("button", { name: "Edit" }));

    await waitFor(() => expect(screen.getByLabelText("Name")).toHaveValue("My languages"));
    expect(screen.getByRole("button", { name: "5" })).toHaveAttribute("aria-pressed", "true");
    expect(screen.getByRole("switch", { name: "Show owner" })).toHaveAttribute(
      "aria-checked",
      "false",
    );

    await user.click(screen.getByRole("button", { name: "10" }));
    await user.click(screen.getByRole("button", { name: "Save changes" }));
    await waitFor(() => expect(updateBadge).toHaveBeenCalled());
    expect(updateBadge.mock.calls[0][0]).toBe(7);
    expect(updateBadge.mock.calls[0][1]).toMatchObject({
      version: 2,
      config: { type: "MOST_USED_LANGUAGES", count: 10, showOwner: false, name: "My languages" },
    });
  });

  it("maps an unsupported stored count back to Top 3 when editing", async () => {
    const user = userEvent.setup();
    localStorage.setItem(
      BADGES_UI_STORAGE_KEY,
      JSON.stringify({ type: "MOST_USED_LANGUAGES", configs: {} }),
    );
    const legacy = { ...savedLanguages, config: { type: "MOST_USED_LANGUAGES", count: 4 } };
    mockOwnerReady([legacy]);
    getBadge.mockResolvedValue(legacy);
    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByText(/langs1/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /More actions for/ }));
    await user.click(screen.getByRole("button", { name: "Edit" }));
    await waitFor(() => expect(screen.getByLabelText("Name")).toHaveValue("My languages"));
    await waitFor(() =>
      expect(screen.getByRole("button", { name: "3" })).toHaveAttribute("aria-pressed", "true"),
    );
    expect(screen.queryByRole("button", { name: /Legacy/ })).not.toBeInTheDocument();
  });

  it("does not list Top repositories badges under the Languages tab", async () => {
    localStorage.setItem(
      BADGES_UI_STORAGE_KEY,
      JSON.stringify({ type: "MOST_USED_LANGUAGES", configs: {} }),
    );
    mockOwnerReady([
      {
        ...savedLanguages,
        id: 8,
        publicId: "toprepo",
        type: "TOP_REPOSITORIES",
        config: { type: "TOP_REPOSITORIES" },
      },
    ]);
    renderAt("/admin/owners/Alpha/badges");
    expect(await screen.findByText("No saved badges yet.")).toBeInTheDocument();
    expect(screen.queryByText(/toprepo/)).not.toBeInTheDocument();
  });
});
