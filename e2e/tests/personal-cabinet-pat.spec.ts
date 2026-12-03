import { expect, test, type Page } from "@playwright/test";

async function mockGitHubLogin(page: Page, login = "newcomer") {
  await page.goto("/login");
  await page.getByRole("link", { name: /sign in with github/i }).click();
  await page.waitForURL(/\/mock\/github\/login\/oauth\/authorize/);
  const target = page.locator(`a[href*='login=${login}']`).first();
  if (await target.count()) {
    await target.click();
  } else {
    await page.locator("a[href*='login=']").first().click();
  }
  await page.waitForURL((url) => !url.pathname.includes("/mock/github"));
}

test.describe("Personal cabinet PAT → discover → track (#254)", () => {
  test("empty cabinet then save PAT and open discovery UI", async ({ page }) => {
    await mockGitHubLogin(page, "newcomer");

    await page.goto("/me");
    await expect(page.getByRole("heading", { name: /your repositories/i })).toBeVisible();
    const addToken = page.getByRole("link", { name: /add github token/i });
    if (await addToken.count()) {
      await addToken.click();
    } else {
      await page.goto("/me/github-access");
    }

    await expect(page.getByRole("heading", { name: /personal github access/i })).toBeVisible();

    // WireMock/mock stack accepts any non-blank PAT shape for user vault storage.
    const token = process.env.E2E_USER_PAT ?? "ghp_e2e_personal_cabinet_token_001";
    await page.getByLabel(/personal access token/i).fill(token);
    await page.getByRole("button", { name: /save token|replace token/i }).click();
    await expect(page.getByText(/version/i)).toBeVisible({ timeout: 30_000 });

    await page.goto("/me");
    await expect(page.getByRole("button", { name: /discover repositories/i })).toBeVisible();
    await page.getByRole("button", { name: /discover repositories/i }).click();
    // Discovery may be empty against WireMock for newcomer; UI must remain usable.
    await expect(page.getByRole("heading", { name: /your repositories/i })).toBeVisible();
  });
});
