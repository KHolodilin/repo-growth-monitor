import { describe, expect, it } from "vitest";
import { anonymousMe, canMutate, mutationBlockedReason, postLogoutPath, type Me } from "./auth";

describe("auth helpers", () => {
  it("detects mutate permission and blocked reasons", () => {
    expect(canMutate(anonymousMe)).toBe(false);
    expect(mutationBlockedReason(null)).toContain("Checking");
    expect(mutationBlockedReason(anonymousMe)).toContain("Sign in");

    const user: Me = {
      ...anonymousMe,
      authenticated: true,
      userId: "1",
      displayName: "User",
      roles: ["USER"],
      actions: [],
    };
    expect(mutationBlockedReason(user)).toContain("Admin role");
    expect(canMutate({ ...user, actions: ["MUTATE"] })).toBe(true);

    const admin: Me = { ...user, roles: ["USER", "ADMIN"], actions: ["MUTATE"] };
    expect(canMutate(admin)).toBe(true);
    expect(mutationBlockedReason(admin)).toBeNull();
    expect(canMutate(undefined)).toBe(false);
    expect(mutationBlockedReason(undefined)).toContain("Checking");
  });

  it("sends admin routes home after Sign out and leaves public URLs alone", () => {
    expect(postLogoutPath("/admin")).toBe("/");
    expect(postLogoutPath("/admin/")).toBe("/");
    expect(postLogoutPath("/admin/owners/northstar/badges")).toBe("/");
    expect(postLogoutPath("/admin/owners/northstar/repositories?x=1")).toBe("/");
    expect(postLogoutPath("/admin/github-access#token")).toBe("/");
    expect(postLogoutPath("/")).toBeNull();
    expect(postLogoutPath("/northstar")).toBeNull();
    expect(postLogoutPath("/northstar/demo")).toBeNull();
    expect(postLogoutPath("/me")).toBeNull();
    expect(postLogoutPath("/administrator")).toBeNull();
  });
});
