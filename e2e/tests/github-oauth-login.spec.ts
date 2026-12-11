import { expect, test } from "@playwright/test";

test.describe("GitHub OAuth mock login (#254)", () => {
  test("sign-in page offers GitHub only and completes mock form login", async ({ page }) => {
    await page.goto("/login");
    await expect(page.getByRole("link", { name: /sign in with github/i })).toBeVisible();
    // App login page has no password form in github mode; credentials are on the mock authorize page.
    await expect(page.locator("form input[type=password]")).toHaveCount(0);

    await page.getByRole("link", { name: /sign in with github/i }).click();
    await expect(page).toHaveURL(/\/mock\/github\/login\/oauth\/authorize/);

    await page.getByLabel(/username or email/i).fill("newcomer");
    await page.getByLabel(/^password$/i).fill("newcomer");
    await page.getByRole("button", { name: /^sign in$/i }).click();

    await page.waitForURL((url) => !url.pathname.includes("/mock/github"));
    await expect(page).not.toHaveURL(/\/login(\?|$)/);

    await page.goto("/me");
    await expect(page.getByRole("heading", { name: /your repositories/i })).toBeVisible();
  });
});
