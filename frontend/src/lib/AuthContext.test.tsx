import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import { AuthProvider, useAuth, useSignOut } from "./AuthContext";
import { anonymousMe } from "./auth";

const { loadMe, signOut } = vi.hoisted(() => ({
  loadMe: vi.fn(),
  signOut: vi.fn(),
}));

vi.mock("./auth", async (importOriginal) => {
  const actual = await importOriginal<typeof import("./auth")>();
  return { ...actual, loadMe, signOut };
});

function Probe() {
  const { me, loading, logout, refresh } = useAuth();
  return (
    <div>
      <span data-testid="loading">{String(loading)}</span>
      <span data-testid="name">{me.displayName ?? "anon"}</span>
      <span data-testid="auth">{String(me.authenticated)}</span>
      <button type="button" onClick={() => void logout()}>
        out
      </button>
      <button type="button" onClick={() => void refresh()}>
        refresh
      </button>
    </div>
  );
}

describe("AuthProvider", () => {
  it("loads me and supports logout/refresh", async () => {
    const user = userEvent.setup();
    loadMe.mockResolvedValue({
      ...anonymousMe,
      authenticated: true,
      userId: "9",
      displayName: "Ada",
      roles: ["USER", "ADMIN"],
      actions: ["MUTATE"],
    });
    signOut.mockResolvedValue(undefined);
    render(
      <AuthProvider>
        <Probe />
      </AuthProvider>,
    );
    await waitFor(() => expect(screen.getByTestId("name")).toHaveTextContent("Ada"));
    expect(screen.getByTestId("auth")).toHaveTextContent("true");
    expect(screen.getByTestId("loading")).toHaveTextContent("false");

    loadMe.mockRejectedValueOnce(new Error("boom"));
    await user.click(screen.getByRole("button", { name: "refresh" }));
    await waitFor(() => expect(screen.getByTestId("auth")).toHaveTextContent("false"));

    loadMe.mockResolvedValue({
      ...anonymousMe,
      authenticated: true,
      displayName: "Ada",
      userId: "9",
      roles: ["USER"],
      actions: [],
    });
    await user.click(screen.getByRole("button", { name: "refresh" }));
    await waitFor(() => expect(screen.getByTestId("name")).toHaveTextContent("Ada"));
    await user.click(screen.getByRole("button", { name: "out" }));
    await waitFor(() => expect(screen.getByTestId("auth")).toHaveTextContent("false"));
    expect(signOut).toHaveBeenCalled();
  });

  it("falls back to anonymous when first load fails", async () => {
    loadMe.mockRejectedValueOnce(new Error("offline"));
    render(
      <AuthProvider>
        <Probe />
      </AuthProvider>,
    );
    await waitFor(() => expect(screen.getByTestId("loading")).toHaveTextContent("false"));
    expect(screen.getByTestId("auth")).toHaveTextContent("false");
  });

  it("useSignOut leaves admin shells for home and keeps public paths", async () => {
    const user = userEvent.setup();
    function SignOutProbe() {
      const signOutAndLeaveAdmin = useSignOut();
      const location = useLocation();
      return (
        <div>
          <span data-testid="path">{location.pathname}</span>
          <button type="button" onClick={() => void signOutAndLeaveAdmin()}>
            out
          </button>
        </div>
      );
    }

    loadMe.mockResolvedValue({
      ...anonymousMe,
      authenticated: true,
      userId: "9",
      displayName: "Ada",
      roles: ["USER", "ADMIN"],
      actions: ["MUTATE"],
    });
    signOut.mockResolvedValue(undefined);

    const adminView = render(
      <MemoryRouter initialEntries={["/admin/owners/northstar/badges"]}>
        <AuthProvider>
          <Routes>
            <Route path="/admin/owners/:owner/badges" element={<SignOutProbe />} />
            <Route path="/" element={<SignOutProbe />} />
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByTestId("path")).toHaveTextContent("/admin/owners/northstar/badges");
    await user.click(screen.getByRole("button", { name: "out" }));
    await waitFor(() => expect(screen.getByTestId("path")).toHaveTextContent("/"));
    adminView.unmount();

    loadMe.mockResolvedValue({
      ...anonymousMe,
      authenticated: true,
      userId: "9",
      displayName: "Ada",
      roles: ["USER", "ADMIN"],
      actions: ["MUTATE"],
    });
    render(
      <MemoryRouter initialEntries={["/northstar"]}>
        <AuthProvider>
          <Routes>
            <Route path="/:owner" element={<SignOutProbe />} />
            <Route path="/" element={<SignOutProbe />} />
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByTestId("path")).toHaveTextContent("/northstar");
    await user.click(screen.getByRole("button", { name: "out" }));
    await waitFor(() => expect(signOut).toHaveBeenCalled());
    await waitFor(() => expect(screen.getByTestId("path")).toHaveTextContent("/northstar"));
  });
});
