import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../lib/api";
import { AuthProvider } from "../lib/AuthContext";
import { anonymousMe } from "../lib/auth";
import type { AdminOwner, OwnerGitHubAccessConnection } from "../lib/ownerGitHubAccessApi";
import { GitHubAccessEntryPage, GitHubAccessPage } from "./GitHubAccessPage";

const {
  api,
  loadMe,
  listAdminOwners,
  getOwnerGitHubAccess,
  addOwnerGitHubToken,
  replaceOwnerGitHubToken,
  deleteOwnerGitHubToken,
  startOwnerGitHubCheck,
  getOwnerGitHubCheck,
} = vi.hoisted(() => ({
  api: vi.fn(),
  loadMe: vi.fn(),
  listAdminOwners: vi.fn(),
  getOwnerGitHubAccess: vi.fn(),
  addOwnerGitHubToken: vi.fn(),
  replaceOwnerGitHubToken: vi.fn(),
  deleteOwnerGitHubToken: vi.fn(),
  startOwnerGitHubCheck: vi.fn(),
  getOwnerGitHubCheck: vi.fn(),
}));

vi.mock("../lib/api", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/api")>();
  return { ...actual, api };
});

vi.mock("../lib/auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/auth")>();
  return { ...actual, loadMe };
});

vi.mock("../lib/ownerGitHubAccessApi", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../lib/ownerGitHubAccessApi")>();
  return {
    ...actual,
    listAdminOwners,
    getOwnerGitHubAccess,
    addOwnerGitHubToken,
    replaceOwnerGitHubToken,
    deleteOwnerGitHubToken,
    startOwnerGitHubCheck,
    getOwnerGitHubCheck,
  };
});

const adminMe = {
  ...anonymousMe,
  authenticated: true,
  userId: "1",
  displayName: "Mock Admin",
  roles: ["USER", "ADMIN"],
  actions: ["MUTATE"],
  ownerLogin: "northstar",
};

const emptyConnection: OwnerGitHubAccessConnection = {
  owner: { id: 10, login: "northstar" },
  configured: false,
  credential: null,
};

const savedConnection: OwnerGitHubAccessConnection = {
  owner: { id: 10, login: "northstar" },
  configured: true,
  credential: {
    name: "northstar · primary",
    description: "Traffic and growth analytics for northstar.",
    version: 1,
    expiresAt: new Date(Date.now() + 42 * 86_400_000).toISOString(),
    lastCheck: {
      id: "chk-1",
      credentialVersion: 1,
      state: "SUCCEEDED",
      checkedAt: new Date(Date.now() - 120_000).toISOString(),
      resultCode: "OK",
      summary: "GitHub accepted the token. Access checks completed.",
    },
  },
};

const adminOwners: AdminOwner[] = [
  { id: 10, login: "northstar", type: "USER", canManageGitHubAccess: true },
];

function mountOwnerPage(path = "/admin/owners/northstar/github-access") {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <Routes>
          <Route path="/admin/owners/:owner/github-access" element={<GitHubAccessPage />} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  );
}

function mountEntry(path = "/admin/github-access") {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <Routes>
          <Route path="/admin/github-access" element={<GitHubAccessEntryPage />} />
          <Route
            path="/admin/owners/:owner/github-access"
            element={<p>owner-page:{/* path param visible via location */}</p>}
          />
          <Route path="/me/github-access" element={<p>personal-github-access</p>} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  );
}

beforeEach(() => {
  api.mockReset();
  loadMe.mockReset();
  listAdminOwners.mockReset();
  getOwnerGitHubAccess.mockReset();
  addOwnerGitHubToken.mockReset();
  replaceOwnerGitHubToken.mockReset();
  deleteOwnerGitHubToken.mockReset();
  startOwnerGitHubCheck.mockReset();
  getOwnerGitHubCheck.mockReset();
  loadMe.mockResolvedValue(adminMe);
  listAdminOwners.mockResolvedValue(adminOwners);
});

afterEach(() => cleanup());

describe("GitHubAccessPage", () => {
  it("shows the empty Add token form when no credential is configured", async () => {
    getOwnerGitHubAccess.mockResolvedValue(emptyConnection);
    const { container } = mountOwnerPage();
    expect(await screen.findByRole("heading", { name: "GitHub access" })).toBeInTheDocument();
    expect(screen.getByText("No token added")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Add your GitHub token" })).toBeInTheDocument();
    expect(screen.queryByLabelText("Name")).not.toBeInTheDocument();
    expect(screen.queryByLabelText("Description (optional)")).not.toBeInTheDocument();
    const tokenInput = screen.getByLabelText("Personal access token");
    expect(tokenInput).toHaveAttribute("type", "text");
    expect(tokenInput).not.toHaveAttribute("type", "password");
    expect(tokenInput).toHaveAttribute("autoComplete", "off");
    expect(tokenInput).toHaveAttribute("name", "github-personal-access-token");
    expect(tokenInput).toHaveClass("pat-secret-input");
    expect(tokenInput).toHaveAttribute("readOnly");
    expect(screen.getByLabelText("Expiration (optional)")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save and check" })).toBeInTheDocument();
    expect(
      screen.getByText("After saving, this token cannot be viewed or copied."),
    ).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "How to create a token" })).toBeInTheDocument();
    expect(screen.getByText("Administration")).toBeInTheDocument();
    expect(screen.getByText("Private by default")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Check access" })).not.toBeInTheDocument();
    expect(screen.queryByText("Owner orbit")).not.toBeInTheDocument();
    expect(screen.queryByText("Resource owner")).not.toBeInTheDocument();
    expect(container.innerHTML).not.toMatch(/f4f5f7/);
    expect(container.querySelector('[class*="bg-[#f4f5f7]"]')).toBeNull();
    expect(container.querySelector('[class*="bg-muted/40"]')).toBeNull();
    expect(container.querySelector("aside")?.className ?? "").not.toMatch(/bg-muted/);
  });

  it("shows the saved connection card without revealing the secret", async () => {
    getOwnerGitHubAccess.mockResolvedValue(savedConnection);
    const { container } = mountOwnerPage();
    expect(await screen.findByRole("heading", { name: "GitHub connection" })).toBeInTheDocument();
    expect(screen.getByText("Fine-grained PAT for GitHub API access.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Check access" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Replace" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Remove" })).toBeInTheDocument();
    expect(screen.getByText("Last check successful.")).toBeInTheDocument();
    expect(
      screen.getByText("Secret saved. Its value cannot be viewed or copied."),
    ).toBeInTheDocument();
    expect(screen.queryByLabelText("Personal access token")).not.toBeInTheDocument();
    expect(screen.queryByText("No token added")).not.toBeInTheDocument();
    expect(screen.queryByText("Owner orbit")).not.toBeInTheDocument();
    expect(screen.queryByText("Resource owner")).not.toBeInTheDocument();
    expect(container.innerHTML).not.toMatch(/f4f5f7/);
    expect(container.querySelector('[class*="bg-muted/40"]')).toBeNull();
  });

  it("Replace Cancel restores the saved card without calling replace", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(savedConnection);
    mountOwnerPage();
    await screen.findByRole("heading", { name: "GitHub connection" });
    await user.click(screen.getByRole("button", { name: "Replace" }));
    expect(screen.getByRole("heading", { name: "Replace GitHub token" })).toBeInTheDocument();
    const replaceToken = screen.getByLabelText("Personal access token");
    expect(replaceToken).toHaveAttribute("type", "text");
    expect(replaceToken).toHaveClass("pat-secret-input");
    expect(replaceToken).toHaveAttribute("autoComplete", "off");
    await user.click(screen.getByRole("button", { name: "Cancel" }));
    expect(await screen.findByRole("heading", { name: "GitHub connection" })).toBeInTheDocument();
    expect(screen.queryByLabelText("Personal access token")).not.toBeInTheDocument();
    expect(replaceOwnerGitHubToken).not.toHaveBeenCalled();
  });

  it("unlocks the masked PAT field on focus without using type=password", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(emptyConnection);
    mountOwnerPage();
    const tokenInput = await screen.findByLabelText("Personal access token");
    expect(tokenInput).toHaveAttribute("readOnly");
    await user.click(tokenInput);
    expect(tokenInput).not.toHaveAttribute("readOnly");
    expect(tokenInput).toHaveAttribute("type", "text");
    await user.type(tokenInput, "ghp_masked_not_password");
    expect(tokenInput).toHaveValue("ghp_masked_not_password");
  });

  it("shows Retry on load error and does not render the empty Add form", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockRejectedValueOnce(new ApiError(500, "boom"));
    mountOwnerPage();
    expect(await screen.findByText("boom")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Retry" })).toBeInTheDocument();
    expect(
      screen.queryByRole("heading", { name: "Add your GitHub token" }),
    ).not.toBeInTheDocument();
    expect(screen.queryByText("No token added")).not.toBeInTheDocument();

    getOwnerGitHubAccess.mockResolvedValueOnce(emptyConnection);
    await user.click(screen.getByRole("button", { name: "Retry" }));
    expect(
      await screen.findByRole("heading", { name: "Add your GitHub token" }),
    ).toBeInTheDocument();
  });

  it("clears the secret field after a successful save", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(emptyConnection);
    addOwnerGitHubToken.mockResolvedValue(savedConnection);
    startOwnerGitHubCheck.mockResolvedValue({ checkId: "chk-2", state: "CHECKING" });
    getOwnerGitHubCheck.mockResolvedValue({
      id: "chk-2",
      credentialVersion: 1,
      state: "SUCCEEDED",
      checkedAt: new Date().toISOString(),
      resultCode: "OK",
      summary: "ok",
    });
    mountOwnerPage();
    await screen.findByRole("heading", { name: "Add your GitHub token" });
    await user.type(screen.getByLabelText("Personal access token"), "ghp_secret_value");
    await user.click(screen.getByRole("button", { name: "Save and check" }));
    await waitFor(() =>
      expect(addOwnerGitHubToken).toHaveBeenCalledWith(
        "northstar",
        expect.objectContaining({ token: "ghp_secret_value" }),
      ),
    );
    await waitFor(() =>
      expect(screen.getByRole("heading", { name: "GitHub connection" })).toBeInTheDocument(),
    );
    expect(screen.queryByDisplayValue("ghp_secret_value")).not.toBeInTheDocument();
  });
});

describe("GitHubAccessPage actions", () => {
  it("confirms remove with required copy then returns to empty form", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(savedConnection);
    deleteOwnerGitHubToken.mockResolvedValue(undefined);
    mountOwnerPage();
    await screen.findByRole("heading", { name: "GitHub connection" });
    await user.click(screen.getByRole("button", { name: "Remove" }));
    expect(
      screen.getByText("Removing this token stops collection for this owner."),
    ).toBeInTheDocument();
    expect(screen.getByText("Saved history is kept.")).toBeInTheDocument();
    expect(screen.getByText("Revoke the original token separately in GitHub.")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Remove token" }));
    await waitFor(() => expect(deleteOwnerGitHubToken).toHaveBeenCalledWith("northstar"));
    expect(
      await screen.findByRole("heading", { name: "Add your GitHub token" }),
    ).toBeInTheDocument();
  });

  it("cancels remove without deleting", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(savedConnection);
    mountOwnerPage();
    await screen.findByRole("heading", { name: "GitHub connection" });
    await user.click(screen.getByRole("button", { name: "Remove" }));
    await user.click(screen.getByRole("button", { name: "Cancel" }));
    expect(screen.getByRole("heading", { name: "GitHub connection" })).toBeInTheDocument();
    expect(deleteOwnerGitHubToken).not.toHaveBeenCalled();
  });

  it("starts Check access and polls until completed", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(savedConnection);
    startOwnerGitHubCheck.mockResolvedValue({ checkId: "chk-poll", state: "CHECKING" });
    getOwnerGitHubCheck.mockResolvedValue({
      id: "chk-poll",
      credentialVersion: 1,
      state: "SUCCEEDED",
      checkedAt: new Date().toISOString(),
      resultCode: "OK",
      summary: "GitHub accepted the token. Access checks completed.",
    });
    mountOwnerPage();
    await screen.findByRole("heading", { name: "GitHub connection" });
    await user.click(screen.getByRole("button", { name: "Check access" }));
    await waitFor(() => expect(startOwnerGitHubCheck).toHaveBeenCalled());
    expect(await screen.findByText("Last check successful.")).toBeInTheDocument();
  });

  it("shows Saved, not checked when check start fails after save", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(emptyConnection);
    addOwnerGitHubToken.mockResolvedValue(savedConnection);
    startOwnerGitHubCheck.mockRejectedValue(new Error("Collector down"));
    mountOwnerPage();
    await screen.findByRole("heading", { name: "Add your GitHub token" });
    await user.type(screen.getByLabelText("Personal access token"), "ghp_z");
    await user.click(screen.getByRole("button", { name: "Save and check" }));
    expect(await screen.findByText(/Saved, not checked/)).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "GitHub connection" })).toBeInTheDocument();
  });

  it("validates required fields before save", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(emptyConnection);
    mountOwnerPage();
    await screen.findByRole("button", { name: "Save and check" });
    await user.click(screen.getByRole("button", { name: "Save and check" }));
    expect(await screen.findByText("Paste a personal access token.")).toBeInTheDocument();
    expect(addOwnerGitHubToken).not.toHaveBeenCalled();
  });

  it("surfaces 409 version conflicts on replace", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(savedConnection);
    replaceOwnerGitHubToken.mockRejectedValue(new ApiError(409, "Version conflict"));
    mountOwnerPage();
    await screen.findByRole("heading", { name: "GitHub connection" });
    await user.click(screen.getByRole("button", { name: "Replace" }));
    await user.type(screen.getByLabelText("Personal access token"), "ghp_new");
    await user.click(screen.getByRole("button", { name: "Replace and check" }));
    expect(await screen.findByText("Version conflict")).toBeInTheDocument();
    expect(screen.getByLabelText("Personal access token")).toBeInTheDocument();
  });

  it("uses the default 409 message when the body is empty", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(savedConnection);
    replaceOwnerGitHubToken.mockRejectedValue(new ApiError(409, ""));
    mountOwnerPage();
    await screen.findByRole("heading", { name: "GitHub connection" });
    await user.click(screen.getByRole("button", { name: "Replace" }));
    await user.type(screen.getByLabelText("Personal access token"), "ghp_new");
    await user.click(screen.getByRole("button", { name: "Replace and check" }));
    expect(
      await screen.findByText(/This connection was updated by someone else/),
    ).toBeInTheDocument();
  });

  it("handles non-Error save and check-start failures", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(emptyConnection);
    addOwnerGitHubToken.mockRejectedValueOnce("nope");
    mountOwnerPage();
    await screen.findByRole("heading", { name: "Add your GitHub token" });
    await user.type(screen.getByLabelText("Personal access token"), "t");
    await user.click(screen.getByRole("button", { name: "Save and check" }));
    expect(await screen.findByText("Save failed")).toBeInTheDocument();

    addOwnerGitHubToken.mockResolvedValueOnce(savedConnection);
    startOwnerGitHubCheck.mockRejectedValueOnce("down");
    await user.type(screen.getByLabelText("Personal access token"), "t2");
    await user.click(screen.getByRole("button", { name: "Save and check" }));
    expect(await screen.findByText("Saved, not checked.")).toBeInTheDocument();
  });

  it("handles Check access failures that are not Error instances", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(savedConnection);
    startOwnerGitHubCheck.mockRejectedValue("blocked");
    mountOwnerPage();
    await screen.findByRole("heading", { name: "GitHub connection" });
    await user.click(screen.getByRole("button", { name: "Check access" }));
    expect(await screen.findByText("Could not start access check")).toBeInTheDocument();
  });

  it("handles remove failures that are not Error instances", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(savedConnection);
    deleteOwnerGitHubToken.mockRejectedValue("no");
    mountOwnerPage();
    await screen.findByRole("heading", { name: "GitHub connection" });
    await user.click(screen.getByRole("button", { name: "Remove" }));
    await user.click(screen.getByRole("button", { name: "Remove token" }));
    expect(await screen.findByText("Remove failed")).toBeInTheDocument();
  });

  it("shows poll errors when check status fails", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(savedConnection);
    startOwnerGitHubCheck.mockResolvedValue({ checkId: "chk-err", state: "CHECKING" });
    getOwnerGitHubCheck.mockRejectedValue(new Error("poll failed"));
    mountOwnerPage();
    await screen.findByRole("heading", { name: "GitHub connection" });
    await user.click(screen.getByRole("button", { name: "Check access" }));
    expect(await screen.findByText("poll failed")).toBeInTheDocument();
  });

  it("renders expiry as Today and In 1 day", async () => {
    getOwnerGitHubAccess.mockResolvedValue({
      ...savedConnection,
      credential: {
        ...savedConnection.credential!,
        expiresAt: new Date(Date.now() + 3600_000).toISOString(),
        lastCheck: {
          ...savedConnection.credential!.lastCheck!,
          checkedAt: new Date(Date.now() - 30_000).toISOString(),
        },
      },
    });
    mountOwnerPage();
    expect(await screen.findByText("Today")).toBeInTheDocument();
    expect(screen.getByText("Just now")).toBeInTheDocument();
    cleanup();

    getOwnerGitHubAccess.mockResolvedValue({
      ...savedConnection,
      credential: {
        ...savedConnection.credential!,
        expiresAt: new Date(Date.now() + 30 * 3600_000).toISOString(),
        lastCheck: {
          ...savedConnection.credential!.lastCheck!,
          checkedAt: new Date(Date.now() - 3600_000).toISOString(),
        },
      },
    });
    mountOwnerPage();
    expect(await screen.findByText("In 1 day")).toBeInTheDocument();
    expect(screen.getByText("1 hour ago")).toBeInTheDocument();
  });

  it("shows guest sign-in with continue for unauthenticated users", async () => {
    loadMe.mockResolvedValue(anonymousMe);
    mountOwnerPage();
    expect(await screen.findByRole("heading", { name: "Sign in required" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Sign in" })).toHaveAttribute(
      "href",
      "/login?continue=%2Fadmin%2Fowners%2Fnorthstar%2Fgithub-access",
    );
  });

  it.each([
    ["TOKEN_REJECTED", "Token rejected."],
    ["PARTIAL_ACCESS", "Partial access."],
    ["RATE_LIMITED", "GitHub rate limit."],
    ["UNAVAILABLE", "Check temporarily unavailable."],
    ["FAILED", "Last check failed."],
    ["NOT_CHECKED", "Not checked."],
    ["CUSTOM", "Last check result."],
  ] as const)("renders %s status on the saved card", async (state, title) => {
    getOwnerGitHubAccess.mockResolvedValue({
      ...savedConnection,
      credential: {
        ...savedConnection.credential!,
        expiresAt: "not-a-date",
        lastCheck: {
          id: `chk-${state}`,
          credentialVersion: 1,
          state,
          checkedAt: "bad",
          resultCode: state,
          summary: null,
        },
      },
    });
    mountOwnerPage();
    expect(await screen.findByText(title)).toBeInTheDocument();
  });

  it("shows a card without last check as Not checked", async () => {
    getOwnerGitHubAccess.mockResolvedValue({
      ...savedConnection,
      credential: {
        ...savedConnection.credential!,
        expiresAt: new Date(Date.now() - 86_400_000).toISOString(),
        lastCheck: null,
      },
    });
    mountOwnerPage();
    expect(await screen.findByText("Not checked.")).toBeInTheDocument();
    expect(screen.getByText("Expired")).toBeInTheDocument();
  });

  it("replaces a token successfully", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(savedConnection);
    replaceOwnerGitHubToken.mockResolvedValue({
      ...savedConnection,
      credential: { ...savedConnection.credential!, version: 2, lastCheck: null },
    });
    startOwnerGitHubCheck.mockResolvedValue({ checkId: "chk-r", state: "CHECKING" });
    getOwnerGitHubCheck.mockResolvedValue({
      id: "chk-r",
      credentialVersion: 2,
      state: "SUCCEEDED",
      checkedAt: new Date().toISOString(),
      resultCode: "OK",
      summary: "ok",
    });
    mountOwnerPage();
    await screen.findByRole("heading", { name: "GitHub connection" });
    await user.click(screen.getByRole("button", { name: "Replace" }));
    await user.type(screen.getByLabelText("Personal access token"), "ghp_replaced");
    await user.click(screen.getByRole("button", { name: "Replace and check" }));
    await waitFor(() =>
      expect(replaceOwnerGitHubToken).toHaveBeenCalledWith(
        "northstar",
        expect.objectContaining({ expectedVersion: 1 }),
      ),
    );
  });

  it("shows check start failure on Check access", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(savedConnection);
    startOwnerGitHubCheck.mockRejectedValue(new Error("busy"));
    mountOwnerPage();
    await screen.findByRole("heading", { name: "GitHub connection" });
    await user.click(screen.getByRole("button", { name: "Check access" }));
    expect(await screen.findByText("busy")).toBeInTheDocument();
  });

  it("shows remove failure", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(savedConnection);
    deleteOwnerGitHubToken.mockRejectedValue(new Error("cannot delete"));
    mountOwnerPage();
    await screen.findByRole("heading", { name: "GitHub connection" });
    await user.click(screen.getByRole("button", { name: "Remove" }));
    await user.click(screen.getByRole("button", { name: "Remove token" }));
    expect(await screen.findByText("cannot delete")).toBeInTheDocument();
  });

  it("shows forbidden when the API denies the owner", async () => {
    getOwnerGitHubAccess.mockRejectedValue(new ApiError(403, "No access"));
    mountOwnerPage();
    expect(await screen.findByText("No access")).toBeInTheDocument();
    expect(
      screen.queryByRole("heading", { name: "Add your GitHub token" }),
    ).not.toBeInTheDocument();
  });

  it("shows missing for 404 owners", async () => {
    getOwnerGitHubAccess.mockRejectedValue(new ApiError(404, "missing"));
    mountOwnerPage();
    expect(await screen.findByText("This owner is unavailable.")).toBeInTheDocument();
  });

  it("surfaces generic save failures", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(emptyConnection);
    addOwnerGitHubToken.mockRejectedValue(new Error("vault down"));
    mountOwnerPage();
    await screen.findByRole("heading", { name: "Add your GitHub token" });
    await user.type(screen.getByLabelText("Personal access token"), "t");
    await user.click(screen.getByRole("button", { name: "Save and check" }));
    expect(await screen.findByText("vault down")).toBeInTheDocument();
  });

  it("validates empty token before save", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(emptyConnection);
    mountOwnerPage();
    await screen.findByRole("heading", { name: "Add your GitHub token" });
    await user.click(screen.getByRole("button", { name: "Save and check" }));
    expect(await screen.findByText("Paste a personal access token.")).toBeInTheDocument();
    expect(addOwnerGitHubToken).not.toHaveBeenCalled();
  });

  it("handles poll failures that are not Error instances", async () => {
    const user = userEvent.setup();
    getOwnerGitHubAccess.mockResolvedValue(savedConnection);
    startOwnerGitHubCheck.mockResolvedValue({ checkId: "chk-x", state: "CHECKING" });
    getOwnerGitHubCheck.mockRejectedValue("status-down");
    mountOwnerPage();
    await screen.findByRole("heading", { name: "GitHub connection" });
    await user.click(screen.getByRole("button", { name: "Check access" }));
    expect(await screen.findByText("Check status failed")).toBeInTheDocument();
  });

  it("shows load skeleton while the connection request is pending", async () => {
    getOwnerGitHubAccess.mockImplementation(() => new Promise(() => undefined));
    mountOwnerPage();
    expect(await screen.findByTestId("github-access-skeleton")).toBeInTheDocument();
  });

  it("treats 401 like forbidden on the owner page", async () => {
    getOwnerGitHubAccess.mockRejectedValue(new ApiError(401, "Sign in required"));
    mountOwnerPage();
    expect(await screen.findByText("Sign in required")).toBeInTheDocument();
    expect(
      screen.queryByRole("heading", { name: "Add your GitHub token" }),
    ).not.toBeInTheDocument();
  });

  it("shows Saved card last-check SUCCESS alias", async () => {
    getOwnerGitHubAccess.mockResolvedValue({
      ...savedConnection,
      credential: {
        ...savedConnection.credential!,
        lastCheck: {
          ...savedConnection.credential!.lastCheck!,
          state: "SUCCESS",
          summary: "alias ok",
        },
      },
    });
    mountOwnerPage();
    expect(await screen.findByText("Last check successful.")).toBeInTheDocument();
    expect(screen.getByText("alias ok")).toBeInTheDocument();
  });

  it("shows missing-owner state when the route owner segment is blank", async () => {
    mountOwnerPage("/admin/owners/%20/github-access");
    expect(await screen.findByText("Owner is required.")).toBeInTheDocument();
  });

  it("covers empty-owner, null userId, empty 403, and non-Error load failures", async () => {
    loadMe.mockResolvedValue({ ...adminMe, userId: null });
    getOwnerGitHubAccess.mockRejectedValueOnce(new ApiError(403, ""));
    mountOwnerPage();
    expect(await screen.findByText("Access denied")).toBeInTheDocument();
    cleanup();

    loadMe.mockResolvedValue(adminMe);
    getOwnerGitHubAccess.mockRejectedValueOnce("load-boom");
    mountOwnerPage();
    expect(await screen.findByText("Failed to load GitHub access")).toBeInTheDocument();
    cleanup();

    getOwnerGitHubAccess.mockResolvedValue({
      ...savedConnection,
      credential: {
        ...savedConnection.credential!,
        lastCheck: {
          id: "live",
          credentialVersion: 1,
          state: "CHECKING",
          checkedAt: null,
          resultCode: null,
          summary: null,
        },
      },
    });
    getOwnerGitHubCheck.mockResolvedValue({
      id: "live",
      credentialVersion: 1,
      state: "SUCCEEDED",
      checkedAt: new Date().toISOString(),
      resultCode: "OK",
      summary: "done",
    });
    mountOwnerPage();
    expect(await screen.findByText("Last check successful.")).toBeInTheDocument();
  });
});

describe("GitHubAccessEntryPage routing", () => {
  it("sends users with zero manageable owners to the personal GitHub access cabinet", async () => {
    listAdminOwners.mockResolvedValue([]);
    mountEntry();
    expect(await screen.findByText("personal-github-access")).toBeInTheDocument();
  });

  it("redirects to the sole owner page when there is exactly one", async () => {
    listAdminOwners.mockResolvedValue(adminOwners);
    render(
      <MemoryRouter initialEntries={["/admin/github-access"]}>
        <AuthProvider>
          <Routes>
            <Route path="/admin/github-access" element={<GitHubAccessEntryPage />} />
            <Route path="/admin/owners/:owner/github-access" element={<p>landed-northstar</p>} />
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByText("landed-northstar")).toBeInTheDocument();
  });

  it("auto-opens the first manageable owner when several are available", async () => {
    listAdminOwners.mockResolvedValue([
      ...adminOwners,
      { id: 11, login: "acme", type: "ORGANIZATION", canManageGitHubAccess: true },
    ]);
    render(
      <MemoryRouter initialEntries={["/admin/github-access"]}>
        <AuthProvider>
          <Routes>
            <Route path="/admin/github-access" element={<GitHubAccessEntryPage />} />
            <Route path="/admin/owners/:owner/github-access" element={<p>landed</p>} />
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByText("landed")).toBeInTheDocument();
  });

  it("shows Retry when admin-owners fails on the entry page", async () => {
    const user = userEvent.setup();
    listAdminOwners.mockRejectedValueOnce(new Error("owners down"));
    mountEntry();
    expect(await screen.findByText("owners down")).toBeInTheDocument();
    listAdminOwners.mockResolvedValueOnce([]);
    await user.click(screen.getByRole("button", { name: "Retry" }));
    expect(await screen.findByText("personal-github-access")).toBeInTheDocument();
  });

  it("shows a generic entry error when admin-owners rejects a non-Error", async () => {
    listAdminOwners.mockRejectedValueOnce("boom");
    mountEntry();
    expect(await screen.findByText("Failed to load owners")).toBeInTheDocument();
  });

  it("prompts guests to sign in on the entry page", async () => {
    loadMe.mockResolvedValue(anonymousMe);
    mountEntry();
    expect(await screen.findByRole("heading", { name: "Sign in required" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Sign in" })).toHaveAttribute(
      "href",
      "/login?continue=%2Fadmin%2Fgithub-access",
    );
  });

  it("shows entry skeleton while admin-owners is pending", () => {
    listAdminOwners.mockImplementation(() => new Promise(() => undefined));
    mountEntry();
    expect(document.querySelector('[aria-busy="true"]')).toBeTruthy();
  });
});
