import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { SignInWithGitHubLink } from "./SignInWithGitHubLink";

describe("SignInWithGitHubLink", () => {
  it("renders the GitHub pill CTA", () => {
    render(<SignInWithGitHubLink href="/login" />);
    const link = screen.getByRole("link", { name: "Sign in with GitHub" });
    expect(link).toHaveAttribute("href", "/login");
    expect(link.className).toContain("bg-white");
    expect(link.className).toContain("rounded-full");
    expect(link.querySelector("svg")).toBeTruthy();
  });
});
