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

type BadgeSnapshot = {
  id: number;
  published: boolean;
};

type PublicationFixtureHandle = {
  originalPublication: PublicationSnapshot | null;
  createdBadgeId: number | null;
  preexistingBadge: BadgeSnapshot | null;
  cleanupRegistered: boolean;
};

function emptyFixtureHandle(): PublicationFixtureHandle {
  return {
    originalPublication: null,
    createdBadgeId: null,
    preexistingBadge: null,
    cleanupRegistered: false,
  };
}

function policiesEqual(left: Policy, right: Policy): boolean {
  return (
    left.dashboard === right.dashboard &&
    left.traffic === right.traffic &&
    left.stats === right.stats &&
    left.search === right.search &&
    left.topics === right.topics &&
    left.growthEvents === right.growthEvents
  );
}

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

async function requireOk(res: { ok(): boolean; status(): number; text(): Promise<string> }, label: string) {
  if (!res.ok()) {
    throw new Error(`${label} failed: HTTP ${res.status()} ${await res.text()}`);
  }
}

async function restorePublicationFixture(
  page: Page,
  ids: ResolvedIds,
  handle: PublicationFixtureHandle,
) {
  const errors: unknown[] = [];
  const headers = {
    ...(await csrfHeaders(page)),
    "Content-Type": "application/json",
  };

  try {
    if (handle.originalPublication != null) {
      const current = await readPublication(page.request, ids.repositoryId);
      if (!policiesEqual(current.configured, handle.originalPublication.configured)) {
        await savePublication(
          page,
          ids.repositoryId,
          handle.originalPublication.configured,
          current.revision,
          `e2e-restore-${Date.now()}`,
        );
      }
    }
  } catch (error) {
    errors.push(error);
  }

  try {
    if (handle.createdBadgeId != null) {
      const deleteRes = await page.request.delete(
        `/api/v1/admin/badges/${handle.createdBadgeId}`,
        { headers },
      );
      await requireOk(deleteRes, `delete test badge ${handle.createdBadgeId}`);
    } else if (handle.preexistingBadge != null) {
      const publishRes = await page.request.put(
        `/api/v1/admin/badges/${handle.preexistingBadge.id}/publication`,
        {
          headers,
          data: { published: handle.preexistingBadge.published },
        },
      );
      await requireOk(
        publishRes,
        `restore preexisting badge ${handle.preexistingBadge.id} publication`,
      );
    }
  } catch (error) {
    errors.push(error);
  }

  if (errors.length === 1) {
    throw errors[0];
  }
  if (errors.length > 1) {
    throw new AggregateError(errors, "publication fixture cleanup failed");
  }
}

async function ensurePublicationFixture(
  page: Page,
  ids: ResolvedIds,
  handle: PublicationFixtureHandle,
): Promise<void> {
  const request = page.request;
  const headers = {
    ...(await csrfHeaders(page)),
    "Content-Type": "application/json",
  };

  // Immutable snapshot before any write; cleanup restores these values.
  const originalPublication = await readPublication(request, ids.repositoryId);
  handle.originalPublication = {
    revision: originalPublication.revision,
    configured: { ...originalPublication.configured },
  };

  let working = originalPublication;
  if (
    !working.configured.traffic ||
    !working.configured.stats ||
    !working.configured.dashboard
  ) {
    await savePublication(
      page,
      ids.repositoryId,
      allOn,
      working.revision,
      `e2e-reset-${Date.now()}`,
    );
    working = await readPublication(request, ids.repositoryId);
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
    handle.createdBadgeId = Number(visitors.id);
  } else {
    handle.preexistingBadge = {
      id: Number(visitors.id),
      published: Boolean(visitors.published),
    };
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
    visitors = await publishRes.json();
  }
  expect(visitors?.published, "traffic impact badge must be published").toBe(true);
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

async function withPublicationFixture(
  page: Page,
  run: (ids: ResolvedIds) => Promise<void>,
) {
  await loginAsOwnerAdmin(page);
  const ids = await resolveNorthstarPulseBoard(page.request);
  const handle = emptyFixtureHandle();
  // Register cleanup before the first mutating setup step so partial setup still restores.
  try {
    await ensurePublicationFixture(page, ids, handle);
    await run(ids);
  } catch (primaryError) {
    try {
      await restorePublicationFixture(page, ids, handle);
    } catch (cleanupError) {
      throw new AggregateError(
        [primaryError, cleanupError],
        "publication scenario and cleanup both failed",
      );
    }
    throw primaryError;
  }
  await restorePublicationFixture(page, ids, handle);
}

test.describe("Repository publication editor (#257)", () => {
  test.describe.configure({ mode: "serial" });

  test("real stack: impact preview, cancel, save & unpublish", async ({
    page,
  }) => {
    await withPublicationFixture(page, async (ids) => {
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
    });
  });

  for (const width of [320, 390, 768, 1440] as const) {
    test(`adaptive editor at ${width}px keeps geometry and draft`, async ({
      page,
    }) => {
      await page.setViewportSize({ width, height: 900 });
      await withPublicationFixture(page, async (ids) => {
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
      });
    });
  }
});
