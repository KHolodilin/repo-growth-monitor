import { expect, test, type Page, type Route } from "@playwright/test";

type Policy = {
  dashboard: boolean;
  traffic: boolean;
  stats: boolean;
  search: boolean;
  topics: boolean;
  growthEvents: boolean;
};

const allPublished: Policy = {
  dashboard: true,
  traffic: true,
  stats: true,
  search: true,
  topics: true,
  growthEvents: true,
};

async function login(page: Page) {
  await page.goto("/login");
  await page.getByRole("link", { name: /sign in with github/i }).click();
  await page.getByLabel(/username or email/i).fill("newcomer");
  await page.getByLabel(/^password$/i).fill("newcomer");
  await page.getByRole("button", { name: /^sign in$/i }).click();
  await page.waitForURL((url) => !url.pathname.includes("/mock/github"));
}

function json(route: Route, body: unknown) {
  return route.fulfill({
    status: 200,
    contentType: "application/json",
    body: JSON.stringify(body),
  });
}

test.describe("Repository publication editor (#257)", () => {
  test("opens inline, previews impact, cancels, and saves", async ({
    page,
  }) => {
    await login(page);
    let configured = { ...allPublished };
    let revision = 1;
    let saveCount = 0;

    await page.route(
      "**/api/v1/admin/repositories/*/publication*",
      async (route) => {
        const request = route.request();
        const url = new URL(request.url());
        const repositoryId = Number(
          url.pathname.match(/repositories\/(\d+)/)?.[1] ?? 1,
        );
        const view = () => ({
          repositoryId,
          ownerId: 1,
          canonicalPath: `/northstar/repository-${repositoryId}`,
          revision,
          configured,
          effective: configured,
          visibility: "PUBLIC",
          visibilityVerifiedAt: "2026-12-05T00:00:00Z",
          publishable: true,
          blockReasons: [],
          allowedActions: ["PREVIEW_IMPACT", "UPDATE"],
        });

        if (url.pathname.endsWith("/impact")) {
          const proposed = (await request.postDataJSON()).configured as Policy;
          return json(route, {
            proposed,
            revision,
            affectedBadges: proposed.traffic
              ? []
              : [
                  {
                    id: 501,
                    publicId: "northstar-visitors",
                    name: "Northstar visitors",
                    type: "METRIC_BADGE",
                    version: 4,
                    reasons: ["TRAFFIC"],
                  },
                ],
            fingerprint: `impact-${revision}-${proposed.traffic}`,
          });
        }

        if (request.method() === "POST") {
          const body = await request.postDataJSON();
          configured = body.configured as Policy;
          revision += 1;
          saveCount += 1;
          return json(route, {
            publication: view(),
            unpublishedBadges: [
              {
                id: 501,
                publicId: "northstar-visitors",
                name: "Northstar visitors",
                type: "METRIC_BADGE",
                version: 4,
                reasons: ["TRAFFIC"],
              },
            ],
          });
        }
        return json(route, view());
      },
    );

    await page.goto("/admin/owners/northstar/repositories");
    const publicationButton = page
      .getByRole("button", { name: "Publication" })
      .first();
    await expect(publicationButton).toBeVisible();
    await publicationButton.click();

    const panel = page.getByRole("region", { name: /publication settings/i });
    await expect(panel).toBeVisible();
    await expect(panel.getByText(/Public path:/)).toBeVisible();
    await panel.getByRole("checkbox", { name: "Traffic" }).uncheck();
    await expect(panel.getByText("Northstar visitors")).toBeVisible();
    await expect(
      panel.getByRole("button", { name: "Save & unpublish 1 badge" }),
    ).toBeVisible();

    await panel.getByRole("button", { name: "Cancel" }).click();
    await expect(
      panel.getByRole("checkbox", { name: "Traffic" }),
    ).toBeChecked();
    await expect(panel.getByRole("button", { name: "Save" })).toBeDisabled();
    expect(saveCount).toBe(0);

    await panel.getByRole("checkbox", { name: "Traffic" }).uncheck();
    await panel
      .getByRole("button", { name: "Save & unpublish 1 badge" })
      .click();
    await expect(
      panel.getByRole("checkbox", { name: "Traffic" }),
    ).not.toBeChecked();
    await expect(panel.getByRole("button", { name: "Save" })).toBeDisabled();
    expect(saveCount).toBe(1);

    await expect
      .poll(() => page.evaluate(() => document.documentElement.scrollWidth))
      .toBeLessThanOrEqual(
        await page.evaluate(() => document.documentElement.clientWidth + 1),
      );
  });
});
