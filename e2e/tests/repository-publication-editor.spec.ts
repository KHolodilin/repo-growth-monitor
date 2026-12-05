import { expect, test, type Page } from "@playwright/test";

const PULSE_BOARD_ID = 1;
const OWNER_ID = 1;

type Policy = {
  dashboard: boolean;
  traffic: boolean;
  stats: boolean;
  search: boolean;
  topics: boolean;
  growthEvents: boolean;
};

const allOn: Policy = {
  dashboard: true,
  traffic: true,
  stats: true,
  search: true,
  topics: true,
  growthEvents: true,
};

async function loginAsOwnerAdmin(page: Page) {
  // Owner-admin for northstar is mock `admin` (not newcomer personal-cabinet).
  await page.goto("/login");
  await page.getByRole("link", { name: /sign in with github/i }).click();
  await page.getByLabel(/username or email/i).fill("admin");
  await page.getByLabel(/^password$/i).fill("admin");
  await page.getByRole("button", { name: /^sign in$/i }).click();
  await page.waitForURL((url) => !url.pathname.includes("/mock/github"));
}

async function csrfHeaders(page: Page): Promise<Record<string, string>> {
  const token = await page.evaluate(() => {
    const match = document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/);
    return match ? decodeURIComponent(match[1]) : "";
  });
  return token ? { "X-XSRF-TOKEN": token } : {};
}

async function ensurePublicationFixture(page: Page) {
  const request = page.request;
  const headers = {
    ...(await csrfHeaders(page)),
    "Content-Type": "application/json",
  };

  const publicationRes = await request.get(
    `/api/v1/admin/repositories/${PULSE_BOARD_ID}/publication`,
  );
  expect(publicationRes.ok()).toBeTruthy();
  const publication = await publicationRes.json();
  if (
    !publication.configured.traffic ||
    !publication.configured.stats ||
    !publication.configured.dashboard
  ) {
    const impactRes = await request.post(
      `/api/v1/admin/repositories/${PULSE_BOARD_ID}/publication/impact`,
      {
        headers,
        data: { configured: allOn, expectedRevision: publication.revision },
      },
    );
    expect(impactRes.ok()).toBeTruthy();
    const impact = await impactRes.json();
    const saveRes = await request.post(
      `/api/v1/admin/repositories/${PULSE_BOARD_ID}/publication`,
      {
        headers: { ...headers, "X-Request-ID": `e2e-reset-${Date.now()}` },
        data: {
          configured: allOn,
          expectedRevision: publication.revision,
          impactFingerprint: impact.fingerprint,
          confirmedBadges: impact.affectedBadges.map(
            (badge: { id: number; version: number }) => ({
              id: badge.id,
              version: badge.version,
            }),
          ),
        },
      },
    );
    expect(saveRes.ok()).toBeTruthy();
  }

  const badgesRes = await request.get(`/api/v1/admin/owners/${OWNER_ID}/badges`);
  expect(badgesRes.ok()).toBeTruthy();
  const badges = await badgesRes.json();
  const items = Array.isArray(badges) ? badges : (badges.items ?? []);
  let visitors = items.find(
    (badge: { publicId?: string; name?: string }) =>
      badge.publicId === "northstar-visitors" || badge.name === "Northstar visitors",
  );

  if (!visitors) {
    const createRes = await request.post(`/api/v1/admin/owners/${OWNER_ID}/badges`, {
      headers: {
        ...headers,
        "Idempotency-Key": `e2e-northstar-visitors-${Date.now()}`,
      },
      data: {
        type: "REPOSITORY",
        theme: "LIGHT",
        period: "30d",
        repositoryId: PULSE_BOARD_ID,
        name: "Northstar visitors",
        format: "COMPACT",
        metrics: ["VIEWS"],
      },
    });
    expect(createRes.ok()).toBeTruthy();
    visitors = await createRes.json();
  }

  if (visitors && visitors.published === false) {
    const publishRes = await request.put(
      `/api/v1/admin/badges/${visitors.id}/publication`,
      {
        headers,
        data: { published: true },
      },
    );
    expect(
      publishRes.ok(),
      `badge republish failed: ${publishRes.status()} ${await publishRes.text()}`,
    ).toBeTruthy();
  }
}

async function openPulseBoardPublication(page: Page) {
  await page.goto("/admin/owners/northstar/repositories");
  const publicationButton = page.locator(
    `button[aria-controls="publication-editor-${PULSE_BOARD_ID}"]`,
  );
  await expect(publicationButton).toBeVisible();
  await publicationButton.click();
  const panel = page.getByRole("region", {
    name: /pulse-board publication settings/i,
  });
  await expect(panel).toBeVisible();
  return panel;
}

test.describe("Repository publication editor (#257)", () => {
  test("real stack: impact preview, cancel, save & unpublish", async ({
    page,
  }) => {
    await loginAsOwnerAdmin(page);
    await ensurePublicationFixture(page);
    const panel = await openPulseBoardPublication(page);

    await expect(panel.getByText(/Public path:/)).toBeVisible();
    await expect(panel.getByRole("checkbox", { name: "Traffic" })).toBeChecked();

    await panel.getByRole("checkbox", { name: "Traffic" }).uncheck();
    await expect(panel.getByText("Northstar visitors")).toBeVisible();
    await expect(
      panel.getByRole("button", { name: /Save & unpublish 1 badge/i }),
    ).toBeVisible();

    await panel.getByRole("button", { name: "Cancel" }).click();
    await expect(panel.getByRole("checkbox", { name: "Traffic" })).toBeChecked();
    await expect(panel.getByRole("button", { name: "Save" })).toBeDisabled();
    await expect(panel.getByText("Northstar visitors")).toHaveCount(0);

    await panel.getByRole("checkbox", { name: "Traffic" }).uncheck();
    await expect(panel.getByText("Northstar visitors")).toBeVisible();
    await panel
      .getByRole("button", { name: /Save & unpublish 1 badge/i })
      .click();
    await expect(panel.getByRole("checkbox", { name: "Traffic" })).not.toBeChecked();
    await expect(panel.getByRole("button", { name: "Save" })).toBeDisabled();

    await expect
      .poll(() => page.evaluate(() => document.documentElement.scrollWidth))
      .toBeLessThanOrEqual(
        await page.evaluate(() => document.documentElement.clientWidth + 1),
      );

    await page.reload();
    const panelAfter = await openPulseBoardPublication(page);
    await expect(panelAfter.getByRole("checkbox", { name: "Traffic" })).not.toBeChecked();
  });

  for (const width of [320, 390, 768, 1440] as const) {
    test(`adaptive editor at ${width}px keeps geometry and draft`, async ({
      page,
    }) => {
      await page.setViewportSize({ width, height: 900 });
      await loginAsOwnerAdmin(page);
      await ensurePublicationFixture(page);
      const panel = await openPulseBoardPublication(page);

      await panel.getByRole("checkbox", { name: "Stats" }).uncheck();
      await expect(panel.getByText(/Unsaved changes/i)).toBeVisible();

      await expect
        .poll(async () =>
          page.evaluate(
            () =>
              document.documentElement.scrollWidth -
              document.documentElement.clientWidth,
          ),
        )
        .toBeLessThanOrEqual(1);

      const panelBox = await panel.boundingBox();
      expect(panelBox).not.toBeNull();
      if (panelBox) {
        expect(panelBox.width).toBeLessThanOrEqual(width + 1);
      }

      await page.setViewportSize({
        width: width === 1440 ? 1024 : Math.min(1440, width + 110),
        height: 900,
      });
      await expect(panel.getByRole("checkbox", { name: "Stats" })).not.toBeChecked();
      await expect(panel.getByText(/Unsaved changes/i)).toBeVisible();
      await panel.getByRole("button", { name: "Cancel" }).click();
      await expect(panel.getByRole("checkbox", { name: "Stats" })).toBeChecked();
    });
  }
});
