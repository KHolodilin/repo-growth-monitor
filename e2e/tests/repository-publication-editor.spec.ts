import { expect, test, type APIRequestContext, type Page } from "@playwright/test";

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

type ResolvedIds = {
  ownerId: number;
  repositoryId: number;
};

type PublicationSnapshot = {
  revision: number;
  configured: Policy;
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

async function resolveNorthstarPulseBoard(request: APIRequestContext): Promise<ResolvedIds> {
  const res = await request.get("/api/v1/admin/repositories");
  expect(res.ok(), `admin repositories failed: ${res.status()}`).toBeTruthy();
  const repos = (await res.json()) as Array<{
    id: number;
    name: string;
    owner: { id: number; login: string };
  }>;
  const pulse = repos.find(
    (repo) =>
      repo.name === "pulse-board" && repo.owner.login.toLowerCase() === "northstar",
  );
  expect(pulse, "northstar/pulse-board must exist in admin repositories").toBeTruthy();
  return { ownerId: pulse!.owner.id, repositoryId: pulse!.id };
}

async function readPublication(
  request: APIRequestContext,
  repositoryId: number,
): Promise<PublicationSnapshot> {
  const publicationRes = await request.get(
    `/api/v1/admin/repositories/${repositoryId}/publication`,
  );
  expect(publicationRes.ok()).toBeTruthy();
  const publication = await publicationRes.json();
  return {
    revision: publication.revision,
    configured: publication.configured as Policy,
  };
}

async function savePublication(
  page: Page,
  repositoryId: number,
  configured: Policy,
  expectedRevision: number,
  requestId: string,
) {
  const request = page.request;
  const headers = {
    ...(await csrfHeaders(page)),
    "Content-Type": "application/json",
  };
  const impactRes = await request.post(
    `/api/v1/admin/repositories/${repositoryId}/publication/impact`,
    {
      headers,
      data: { configured, expectedRevision },
    },
  );
  expect(impactRes.ok(), await impactRes.text()).toBeTruthy();
  const impact = await impactRes.json();
  const saveRes = await request.post(
    `/api/v1/admin/repositories/${repositoryId}/publication`,
    {
      headers: { ...headers, "X-Request-ID": requestId },
      data: {
        configured,
        expectedRevision,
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
  expect(saveRes.ok(), await saveRes.text()).toBeTruthy();
}

async function ensurePublicationFixture(
  page: Page,
  ids: ResolvedIds,
): Promise<{ baseline: PublicationSnapshot; badgeId: number | null; badgeWasPublished: boolean }> {
  const request = page.request;
  const headers = {
    ...(await csrfHeaders(page)),
    "Content-Type": "application/json",
  };

  const baseline = await readPublication(request, ids.repositoryId);
  if (
    !baseline.configured.traffic ||
    !baseline.configured.stats ||
    !baseline.configured.dashboard
  ) {
    await savePublication(
      page,
      ids.repositoryId,
      allOn,
      baseline.revision,
      `e2e-reset-${Date.now()}`,
    );
  }

  const badgesRes = await request.get(`/api/v1/admin/owners/${ids.ownerId}/badges`);
  expect(badgesRes.ok()).toBeTruthy();
  const badges = await badgesRes.json();
  const items = Array.isArray(badges) ? badges : (badges.items ?? []);
  let visitors = items.find(
    (badge: { publicId?: string; name?: string; repositoryId?: number }) =>
      badge.publicId === "northstar-visitors" ||
      badge.name === "Northstar visitors" ||
      (badge.repositoryId === ids.repositoryId && badge.name === "Northstar visitors"),
  );
  let createdBadge = false;

  if (!visitors) {
    const createRes = await request.post(`/api/v1/admin/owners/${ids.ownerId}/badges`, {
      headers: {
        ...headers,
        "Idempotency-Key": `e2e-northstar-visitors-${Date.now()}`,
      },
      data: {
        type: "REPOSITORY",
        theme: "LIGHT",
        period: "30d",
        repositoryId: ids.repositoryId,
        name: "Northstar visitors",
        format: "COMPACT",
        metrics: ["VIEWS"],
      },
    });
    expect(createRes.ok(), await createRes.text()).toBeTruthy();
    visitors = await createRes.json();
    createdBadge = true;
  }

  const badgeWasPublished = Boolean(visitors?.published);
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
    visitors = await publishRes.json();
  }
  expect(visitors?.published, "traffic impact badge must be published").toBe(true);

  return {
    baseline: await readPublication(request, ids.repositoryId),
    badgeId: visitors ? Number(visitors.id) : null,
    badgeWasPublished: createdBadge ? false : badgeWasPublished,
  };
}

async function restorePublicationFixture(
  page: Page,
  ids: ResolvedIds,
  baseline: PublicationSnapshot,
  badgeId: number | null,
  badgeWasPublished: boolean,
) {
  try {
    const current = await readPublication(page.request, ids.repositoryId);
    const same =
      current.configured.dashboard === baseline.configured.dashboard &&
      current.configured.traffic === baseline.configured.traffic &&
      current.configured.stats === baseline.configured.stats &&
      current.configured.search === baseline.configured.search &&
      current.configured.topics === baseline.configured.topics &&
      current.configured.growthEvents === baseline.configured.growthEvents;
    if (!same) {
      await savePublication(
        page,
        ids.repositoryId,
        baseline.configured,
        current.revision,
        `e2e-restore-${Date.now()}`,
      );
    }
    if (badgeId != null) {
      const headers = {
        ...(await csrfHeaders(page)),
        "Content-Type": "application/json",
      };
      await page.request.put(`/api/v1/admin/badges/${badgeId}/publication`, {
        headers,
        data: { published: badgeWasPublished },
      });
    }
  } catch {
    // Best-effort restore so a failed assertion still leaves shared DB usable.
  }
}

async function openPulseBoardPublication(page: Page, repositoryId: number) {
  await page.goto("/admin/owners/northstar/repositories");
  const publicationButton = page.locator(
    `button[aria-controls="publication-editor-${repositoryId}"]`,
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
  test.describe.configure({ mode: "serial" });

  test("real stack: impact preview, cancel, save & unpublish", async ({
    page,
  }) => {
    await loginAsOwnerAdmin(page);
    const ids = await resolveNorthstarPulseBoard(page.request);
    const fixture = await ensurePublicationFixture(page, ids);
    try {
      // Reload after fixture writes so the editor binds the current publication revision.
      await page.goto("/admin/owners/northstar/repositories");
      await page.waitForLoadState("networkidle");
      const panel = await openPulseBoardPublication(page, ids.repositoryId);

      await expect(panel.getByText(/Public path:/)).toBeVisible();
      await expect(panel.getByRole("checkbox", { name: "Traffic" })).toBeChecked();
      await expect(panel.getByText(/Publication revision conflict/i)).toHaveCount(0);

      await panel.getByRole("checkbox", { name: "Traffic" }).uncheck();
      await expect(panel.getByText(/Checking published badge dependencies/i)).toHaveCount(0);
      await expect(panel.getByText(/Publication revision conflict/i)).toHaveCount(0);
      await expect(panel.getByText("Northstar visitors")).toBeVisible();
      await expect(
        panel.getByRole("button", { name: /Save & unpublish 1 badge/i }),
      ).toBeVisible();

      await panel.getByRole("button", { name: "Cancel" }).click();
      await expect(panel.getByRole("checkbox", { name: "Traffic" })).toBeChecked();
      await expect(panel.getByRole("button", { name: "Save" })).toBeDisabled();
      await expect(panel.getByText("Northstar visitors")).toHaveCount(0);

      // Re-open editor after cancel so impact uses a fresh revision snapshot.
      await page.goto("/admin/owners/northstar/repositories");
      await page.waitForLoadState("networkidle");
      const panelAgain = await openPulseBoardPublication(page, ids.repositoryId);
      await expect(panelAgain.getByRole("checkbox", { name: "Traffic" })).toBeChecked();
      await panelAgain.getByRole("checkbox", { name: "Traffic" }).uncheck();
      await expect(panelAgain.getByText(/Checking published badge dependencies/i)).toHaveCount(0);
      await expect(panelAgain.getByText(/Publication revision conflict/i)).toHaveCount(0);
      await expect(panelAgain.getByText("Northstar visitors")).toBeVisible();
      await panelAgain
        .getByRole("button", { name: /Save & unpublish 1 badge/i })
        .click();
      await expect(panelAgain.getByText(/Publication revision conflict/i)).toHaveCount(0);
      await expect(panelAgain.getByRole("checkbox", { name: "Traffic" })).not.toBeChecked();
      await expect(panelAgain.getByRole("button", { name: "Save" })).toBeDisabled();

      await expect
        .poll(() => page.evaluate(() => document.documentElement.scrollWidth))
        .toBeLessThanOrEqual(
          await page.evaluate(() => document.documentElement.clientWidth + 1),
        );

      const persisted = await readPublication(page.request, ids.repositoryId);
      expect(persisted.configured.traffic).toBe(false);

      await page.reload();
      await page.waitForLoadState("networkidle");
      const panelAfter = await openPulseBoardPublication(page, ids.repositoryId);
      await expect(panelAfter.getByRole("checkbox", { name: "Traffic" })).not.toBeChecked();
    } finally {
      await restorePublicationFixture(
        page,
        ids,
        fixture.baseline,
        fixture.badgeId,
        fixture.badgeWasPublished,
      );
    }
  });

  for (const width of [320, 390, 768, 1440] as const) {
    test(`adaptive editor at ${width}px keeps geometry and draft`, async ({
      page,
    }) => {
      await page.setViewportSize({ width, height: 900 });
      await loginAsOwnerAdmin(page);
      const ids = await resolveNorthstarPulseBoard(page.request);
      const fixture = await ensurePublicationFixture(page, ids);
      try {
        const panel = await openPulseBoardPublication(page, ids.repositoryId);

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
      } finally {
        await restorePublicationFixture(
          page,
          ids,
          fixture.baseline,
          fixture.badgeId,
          fixture.badgeWasPublished,
        );
      }
    });
  }
});
