import { expect, test } from "@playwright/test";

test.describe("GitHub OAuth mock login (#254)", () => {
  test("sign-in page offers GitHub only and completes mock picker login", async ({ page }) => {
    await page.goto("/login");
    await expect(page.getByRole("link", { name: /sign in with github/i })).toBeVisible();
    await expect(page.locator("form input[type=password]")).toHaveCount(0);

    await page.getByRole("link", { name: /sign in with github/i }).click();
    await expect(page).toHaveURL(/\/mock\/github\/login\/oauth\/authorize/);

    const newcomer = page.getByRole("link", { name: /newcomer/i }).first();
    if (await newcomer.count()) {
      await newcomer.click();
    } else {
      // Fallback: first enabled login button from the emulator picker.
      await page.locator("a[href*='login=']").first().click();
    }

    await page.waitForURL((url) => !url.pathname.includes("/mock/github"));
    await expect(page).not.toHaveURL(/\/login(\?|$)/);

    await page.goto("/me");
    await expect(page.getByRole("heading", { name: /your repositories/i })).toBeVisible();
  });
});
