import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { Repository } from "../lib/api";
import type {
  PublicationAdminView,
  PublicationImpact,
  PublicationPolicy,
} from "../lib/publicationApi";
import { repository } from "../test/fixtures";
import { RepositoriesPage } from "./RepositoriesPage";

const { api } = vi.hoisted(() => ({ api: vi.fn() }));
vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/api")>();
  return { ...actual, api };
});

const secondRepository: Repository = {
  ...repository,
  id: 14,
  name: "another-repository",
  fullName: "KHolodilin/another-repository",
};

const configured: PublicationPolicy = {
  dashboard: true,
  traffic: true,
  stats: true,
  search: true,
  topics: true,
  growthEvents: true,
};

function publication(repositoryId: number, policy = configured): PublicationAdminView {
  const repo = repositoryId === secondRepository.id ? secondRepository : repository;
  return {
    repositoryId,
    ownerId: repo.owner.id,
    canonicalPath: `/${repo.fullName}`,
    revision: 3,
    configured: policy,
    effective: policy,
    visibility: "PUBLIC",
    visibilityVerifiedAt: "2026-12-05T00:00:00Z",
    publishable: true,
    blockReasons: [],
    allowedActions: ["PREVIEW_IMPACT", "UPDATE"],
  };
}

function impact(proposed: PublicationPolicy): PublicationImpact {
  const affectedBadges = proposed.traffic
    ? []
    : [
        {
          id: 81,
          publicId: "badge-public-id",
          name: "Repository visitors badge",
          type: "METRIC_BADGE",
          version: 7,
          reasons: ["TRAFFIC"],
        },
      ];
  return {
    proposed,
    revision: 3,
    affectedBadges,
    fingerprint: `fingerprint-${proposed.traffic}`,
  };
}

function requestBody(init?: RequestInit) {
  if (typeof init?.body !== "string") throw new Error("Expected a JSON request body");
  return JSON.parse(init.body) as Record<string, unknown>;
}

describe("repository publication editor", () => {
  beforeEach(() => {
    sessionStorage.clear();
    api.mockReset();
  });

  it("preserves drafts while switching, previews badge impact, cancels, and saves once", async () => {
    const user = userEvent.setup();
    let saveCalls = 0;
    let savedBody: Record<string, unknown> | null = null;
    api.mockImplementation((path: string, init?: RequestInit) => {
      const url = String(path);
      if (url.includes("/system/status")) {
        return Promise.resolve({ tokenState: "OK", rateLimitReset: null });
      }
      const publicationMatch = url.match(/repositories\/(\d+)\/publication$/);
      if (publicationMatch && (!init?.method || init.method === "GET")) {
        return Promise.resolve(publication(Number(publicationMatch[1])));
      }
      if (url.endsWith("/publication/impact")) {
        const body = requestBody(init) as unknown as { configured: PublicationPolicy };
        return Promise.resolve(impact(body.configured));
      }
      if (publicationMatch && init?.method === "POST") {
        saveCalls += 1;
        savedBody = requestBody(init);
        const body = savedBody as unknown as { configured: PublicationPolicy };
        return Promise.resolve({
          publication: {
            ...publication(Number(publicationMatch[1]), body.configured),
            revision: 4,
          },
          unpublishedBadges: impact(body.configured).affectedBadges,
        });
      }
      if (url.includes("/admin/repositories")) {
        return Promise.resolve([repository, secondRepository]);
      }
      return Promise.resolve([]);
    });

    render(
      <MemoryRouter>
        <RepositoriesPage />
      </MemoryRouter>,
    );

    const publishedLabels = await screen.findAllByText("Published");
    expect(publishedLabels).toHaveLength(2);
    for (const label of publishedLabels) {
      expect(label).toHaveClass("font-bold", "text-emerald-700");
    }
    const buttons = screen.getAllByRole("button", { name: "Edit" });
    await user.click(buttons[0]);
    const firstPanel = screen.getByRole("region", {
      name: `${repository.name} publication settings`,
    });
    expect(
      within(firstPanel).getByText(`Public path: /${repository.fullName}`),
    ).toBeInTheDocument();
    expect(within(firstPanel).getByText("Public and verified")).toBeInTheDocument();

    expect(within(firstPanel).getByRole("checkbox", { name: "Track repository" })).toBeChecked();
    await user.click(within(firstPanel).getByRole("checkbox", { name: "Publish repository page" }));
    const notPublished = screen.getAllByText("Not published");
    expect(notPublished.length).toBeGreaterThan(0);
    expect(notPublished[0]).toHaveClass("text-muted-foreground");
    expect(notPublished[0]).not.toHaveClass("font-bold", "text-emerald-700");
    await user.click(within(firstPanel).getByRole("checkbox", { name: "Publish repository page" }));
    expect(
      within(firstPanel).getByRole("checkbox", { name: "Publish repository page" }),
    ).toBeChecked();

    await user.click(within(firstPanel).getByRole("checkbox", { name: "Traffic" }));
    expect(await within(firstPanel).findByText("Repository visitors badge")).toBeInTheDocument();
    expect(within(firstPanel).getByText(/Metric.*Traffic/)).toBeInTheDocument();
    expect(
      within(firstPanel).getByRole("button", { name: "Save & unpublish 1 badge" }),
    ).toBeEnabled();

    await user.click(buttons[1]);
    expect(
      screen.getByRole("region", { name: `${secondRepository.name} publication settings` }),
    ).toBeInTheDocument();
    await user.click(buttons[0]);
    const reopened = screen.getByRole("region", {
      name: `${repository.name} publication settings`,
    });
    expect(within(reopened).getByRole("checkbox", { name: "Traffic" })).not.toBeChecked();
    expect(within(reopened).getByText("Repository visitors badge")).toBeInTheDocument();

    await user.click(within(reopened).getByRole("button", { name: "Cancel" }));
    expect(within(reopened).getByRole("checkbox", { name: "Traffic" })).toBeChecked();
    expect(within(reopened).getByRole("button", { name: "Save" })).toBeDisabled();
    expect(saveCalls).toBe(0);

    await user.click(within(reopened).getByRole("checkbox", { name: "Traffic" }));
    const save = await within(reopened).findByRole("button", {
      name: "Save & unpublish 1 badge",
    });
    await user.dblClick(save);
    await waitFor(() => expect(saveCalls).toBe(1));
    await waitFor(() =>
      expect(within(reopened).getByRole("button", { name: "Save" })).toBeDisabled(),
    );
    expect(savedBody).toMatchObject({
      configured: { ...configured, traffic: false },
      expectedRevision: 3,
      impactFingerprint: "fingerprint-false",
      confirmedBadges: [{ id: 81, version: 7 }],
    });
  });

  it("retains child preferences while the master publication flag is off", async () => {
    const user = userEvent.setup();
    api.mockImplementation((path: string, init?: RequestInit) => {
      const url = String(path);
      if (url.includes("/system/status")) {
        return Promise.resolve({ tokenState: "OK", rateLimitReset: null });
      }
      if (url.endsWith("/publication/impact")) {
        const body = requestBody(init) as unknown as { configured: PublicationPolicy };
        return Promise.resolve(impact(body.configured));
      }
      if (url.endsWith("/publication")) return Promise.resolve(publication(repository.id));
      if (url.includes("/admin/repositories")) return Promise.resolve([repository]);
      return Promise.resolve([]);
    });

    render(
      <MemoryRouter>
        <RepositoriesPage />
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Edit" }));
    const panel = screen.getByRole("region", {
      name: `${repository.name} publication settings`,
    });
    await user.click(within(panel).getByRole("checkbox", { name: "Publish repository page" }));
    for (const label of [
      "Traffic",
      "Stats",
      "Search Visibility",
      "Topics Visibility",
      "Growth Events",
    ]) {
      expect(within(panel).getByRole("checkbox", { name: label })).toBeChecked();
      expect(within(panel).getByRole("checkbox", { name: label })).toBeDisabled();
    }
    expect(within(panel).getByText("Unsaved changes")).toBeInTheDocument();
    await user.click(within(panel).getByRole("checkbox", { name: "Publish repository page" }));
    expect(within(panel).getByRole("button", { name: "Save" })).toBeDisabled();
    expect(within(panel).queryByText("Unsaved changes")).not.toBeInTheDocument();
  });

  it("explains unavailable publication and reports impact and save errors without losing the draft", async () => {
    const user = userEvent.setup();
    let impactFails = true;
    api.mockImplementation((path: string, init?: RequestInit) => {
      const url = String(path);
      if (url.includes("/system/status")) {
        return Promise.resolve({ tokenState: "OK", rateLimitReset: null });
      }
      if (url.endsWith("/publication/impact")) {
        if (impactFails) return Promise.reject(new Error("Impact changed; retry"));
        const body = requestBody(init) as unknown as { configured: PublicationPolicy };
        return Promise.resolve({ ...impact(body.configured), affectedBadges: [] });
      }
      if (url.endsWith("/publication") && init?.method === "POST") {
        return Promise.reject(new Error("Publication revision conflict"));
      }
      if (url.endsWith("/publication")) {
        return Promise.resolve({
          ...publication(repository.id),
          effective: { ...configured, dashboard: false },
          visibility: "PRIVATE",
          visibilityVerifiedAt: "not-a-date",
          publishable: false,
          blockReasons: [
            "RESERVED_PUBLIC_NAMESPACE",
            "VISIBILITY_NOT_PUBLIC",
            "VISIBILITY_NOT_VERIFIED",
            "VISIBILITY_VERIFICATION_EXPIRED",
            "VISIBILITY_VERIFICATION_IN_FUTURE",
          ],
        });
      }
      if (url.includes("/admin/repositories")) return Promise.resolve([repository]);
      return Promise.resolve([]);
    });

    render(
      <MemoryRouter>
        <RepositoriesPage />
      </MemoryRouter>,
    );
    expect(await screen.findByText("Publication unavailable")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Edit" }));
    const panel = screen.getByRole("region", {
      name: `${repository.name} publication settings`,
    });
    expect(within(panel).getByText("Private repository")).toBeInTheDocument();
    expect(within(panel).getByText("Verified not-a-date")).toBeInTheDocument();
    expect(
      within(panel).getByText(/public owner or repository path is reserved/i),
    ).toBeInTheDocument();
    expect(within(panel).getByText(/not public/i)).toBeInTheDocument();
    expect(within(panel).getByText(/not been verified/i)).toBeInTheDocument();
    expect(within(panel).getByText(/has expired/i)).toBeInTheDocument();
    expect(within(panel).getByText(/invalid timestamp/i)).toBeInTheDocument();

    await user.click(within(panel).getByRole("checkbox", { name: "Stats" }));
    expect(await within(panel).findByRole("alert")).toHaveTextContent("Impact changed; retry");
    expect(within(panel).getByRole("button", { name: "Save" })).toBeDisabled();
    expect(within(panel).getByRole("checkbox", { name: "Stats" })).not.toBeChecked();

    impactFails = false;
    await user.click(within(panel).getByRole("checkbox", { name: "Search Visibility" }));
    const save = await within(panel).findByRole("button", { name: "Save" });
    expect(save).toBeEnabled();
    await user.click(save);
    expect(await within(panel).findByRole("alert")).toHaveTextContent(
      "Publication revision conflict",
    );
    expect(within(panel).getByRole("checkbox", { name: "Stats" })).not.toBeChecked();
    expect(within(panel).getByRole("checkbox", { name: "Search Visibility" })).not.toBeChecked();
  });

  it("saves tracking from the publication panel without a second save path", async () => {
    const user = userEvent.setup();
    const confirm = vi.spyOn(window, "confirm").mockReturnValue(true);
    let trackingCalls = 0;
    api.mockImplementation((path: string, init?: RequestInit) => {
      const url = String(path);
      if (url.includes("/system/status")) {
        return Promise.resolve({ tokenState: "OK", rateLimitReset: null });
      }
      if (url.includes("/tracking")) {
        trackingCalls += 1;
        return Promise.resolve({ ...repository, trackingEnabled: false });
      }
      if (url.endsWith("/publication/impact")) {
        const body = requestBody(init) as unknown as { configured: PublicationPolicy };
        return Promise.resolve(impact(body.configured));
      }
      if (url.endsWith("/publication")) return Promise.resolve(publication(repository.id));
      if (url.includes("/admin/repositories")) return Promise.resolve([repository]);
      return Promise.resolve([]);
    });

    render(
      <MemoryRouter>
        <RepositoriesPage />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("checkbox", { name: "Tracked" })).toBeDisabled();
    await user.click(screen.getByRole("button", { name: "Edit" }));
    const panel = screen.getByRole("region", {
      name: `${repository.name} publication settings`,
    });
    await user.click(within(panel).getByRole("checkbox", { name: "Track repository" }));
    await user.click(within(panel).getByRole("button", { name: "Save" }));
    await waitFor(() => expect(trackingCalls).toBe(1));
    expect(await screen.findByRole("checkbox", { name: "Not tracked" })).toBeDisabled();
    expect(screen.queryByRole("checkbox", { name: "Tracked" })).not.toBeInTheDocument();
    confirm.mockRestore();
  });

  it("shows a load failure and an unpublished status", async () => {
    const user = userEvent.setup();
    let failPublication = true;
    api.mockImplementation((path: string) => {
      const url = String(path);
      if (url.includes("/system/status")) {
        return Promise.resolve({ tokenState: "OK", rateLimitReset: null });
      }
      if (url.endsWith("/publication")) {
        if (failPublication) return Promise.reject(new Error("publication service offline"));
        const unpublished = {
          ...configured,
          dashboard: false,
          traffic: false,
          stats: false,
          search: false,
          topics: false,
          growthEvents: false,
        };
        return Promise.resolve(publication(repository.id, unpublished));
      }
      if (url.includes("/admin/repositories")) return Promise.resolve([repository]);
      return Promise.resolve([]);
    });
    const first = render(
      <MemoryRouter>
        <RepositoriesPage />
      </MemoryRouter>,
    );
    await user.click(await screen.findByRole("button", { name: "Edit" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("publication service offline");
    first.unmount();

    failPublication = false;
    render(
      <MemoryRouter>
        <RepositoriesPage />
      </MemoryRouter>,
    );
    expect(await screen.findByText("Not published")).toBeInTheDocument();
  });
});
