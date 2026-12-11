import { expect, test, type APIRequestContext, type Page } from "@playwright/test";

type RepoRow = {
  id: number;
  name: string;
  owner: { id: number; login: string };
  trackingEnabled?: boolean;
};

const CONTROL_REPOS = [
  "pulse-board",
  "signal-router",
  "lake-ingest",
  "edge-cache",
  "schema-forge",
] as const;

async function loginAsOwnerAdmin(page: Page) {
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

async function listAdminRepos(request: APIRequestContext): Promise<RepoRow[]> {
  const res = await request.get("/api/v1/admin/repositories");
  expect(res.ok(), `admin repositories failed: ${res.status()}`).toBeTruthy();
  return (await res.json()) as RepoRow[];
}

async function collectRepository(
  page: Page,
  request: APIRequestContext,
  repositoryId: number,
): Promise<string> {
  const headers = {
    ...(await csrfHeaders(page)),
    "Content-Type": "application/json",
    "Idempotency-Key": `e2e-languages-collect-${repositoryId}-${Date.now()}`,
  };
  const res = await request.post(`/api/v1/repositories/${repositoryId}/collections`, {
    headers,
    data: {},
  });
  expect(
    res.ok(),
    `collect failed for ${repositoryId}: ${res.status()} ${await res.text()}`,
  ).toBeTruthy();
  const body = (await res.json()) as { requestId: string };
  expect(body.requestId).toBeTruthy();
  return body.requestId;
}

async function waitForLanguagesTask(
  request: APIRequestContext,
  requestId: string,
  timeoutMs = 180_000,
) {
  const started = Date.now();
  while (Date.now() - started < timeoutMs) {
    const res = await request.get(`/api/v1/collection-requests/${requestId}`);
    expect(res.ok(), `status ${res.status()}`).toBeTruthy();
    const body = (await res.json()) as {
      tasks?: Array<{ taskType?: string; type?: string; status?: string; state?: string }>;
    };
    const languages = (body.tasks ?? []).find(
      (task) => (task.taskType ?? task.type) === "LANGUAGES",
    );
    const languageState = languages?.state ?? languages?.status;
    if (languageState === "SUCCEEDED" || languageState === "SUCCESS") {
      return;
    }
    if (
      languageState === "FAILED" ||
      languageState === "CANCELLED" ||
      languageState === "DEAD" ||
      languageState === "ATTEMPT_LIMIT" ||
      languageState === "RESULT_UNAVAILABLE"
    ) {
      throw new Error(`LANGUAGES failed: ${JSON.stringify(languages)}`);
    }
    await new Promise((resolve) => setTimeout(resolve, 1500));
  }
  throw new Error(`Timed out waiting for LANGUAGES on request ${requestId}`);
}

async function wireMockLanguagesHits(repoName: string): Promise<number> {
  const res = await fetch("http://localhost:8081/__admin/requests/count", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      method: "GET",
      urlPath: `/repos/northstar/${repoName}/languages`,
    }),
  });
  expect(res.ok).toBeTruthy();
  const body = (await res.json()) as { count: number };
  return body.count;
}

test.describe("Most used languages badge (#268)", () => {
  test("collect → Languages tab → save → public SVG matches control aggregate", async ({
    page,
  }) => {
    test.setTimeout(360_000);
    await loginAsOwnerAdmin(page);
    const api = page.request;
    const repos = await listAdminRepos(api);
    const northstar = repos.filter((repo) => repo.owner.login.toLowerCase() === "northstar");
    expect(northstar.length).toBeGreaterThanOrEqual(CONTROL_REPOS.length);

    // Collect the control repos that define the byte aggregate. Wait only for LANGUAGES —
    // sibling STATS/TRAFFIC tasks may still be pacing under the mock GitHub budget.
    for (const name of CONTROL_REPOS) {
      const repo = northstar.find((row) => row.name === name);
      expect(repo, `missing control repo ${name}`).toBeTruthy();
      const requestId = await collectRepository(page, api, repo!.id);
      await waitForLanguagesTask(api, requestId);
    }

    for (const name of CONTROL_REPOS) {
      const hits = await wireMockLanguagesHits(name);
      expect(hits, `WireMock languages hits for ${name}`).toBeGreaterThan(0);
    }

    await page.goto("/admin/owners/northstar/badges");
    await page.getByRole("tab", { name: "Languages" }).click();
    await expect(page.getByText(/ranked automatically by code volume/i)).toBeVisible();

    await page.getByRole("button", { name: /Save badge & get Markdown/i }).click();
    await expect(page.getByText(/\/api\/v1\/badges\//)).toBeVisible({ timeout: 30_000 });

    const markdownText = await page.locator("body").innerText();
    const publicIdMatch = markdownText.match(/\/badges\/([A-Za-z0-9_-]+)\/image\.svg/);
    expect(publicIdMatch, "publicId in page markdown").toBeTruthy();
    const publicId = publicIdMatch![1];

    // Public SVG without admin session
    const svgRes = await fetch(`http://localhost:8082/api/v1/badges/${publicId}/image.svg`);
    expect(svgRes.ok, `public svg ${svgRes.status}`).toBeTruthy();
    const svg = await svgRes.text();
    expect(svg).toContain("Most used languages");
    expect(svg).toContain("TypeScript");
    expect(svg).toContain("45%");
    expect(svg).toContain("Java");
    expect(svg).toContain("20%");
    expect(svg).toContain("Python");
    expect(svg).toContain("12%");
    expect(svg).toContain("Other");
    expect(svg).toContain("23%");
    expect(svg).not.toContain("999999999");

    await page.getByRole("button", { name: "5", exact: true }).click();
    await page.getByRole("button", { name: /Save badge|Update badge|Save changes/i }).first().click();
    await expect
      .poll(async () => {
        const again = await fetch(`http://localhost:8082/api/v1/badges/${publicId}/image.svg`);
        return again.text();
      })
      .toContain("JavaScript");
    const top5 = await (await fetch(`http://localhost:8082/api/v1/badges/${publicId}/image.svg`)).text();
    expect(top5).toContain("8%");
    expect(top5).toContain("HTML");
    expect(top5).toContain("6%");
    expect(top5).toContain("9%");

    await page.getByRole("button", { name: "10", exact: true }).click();
    await page.getByRole("button", { name: /Save badge|Update badge|Save changes/i }).first().click();
    await expect
      .poll(async () => {
        const again = await fetch(`http://localhost:8082/api/v1/badges/${publicId}/image.svg`);
        return again.text();
      })
      .toContain("Dockerfile");
    const top10 = await (await fetch(`http://localhost:8082/api/v1/badges/${publicId}/image.svg`)).text();
    expect(top10).toContain("2%");
    expect(top10).not.toMatch(/>\s*Other\s*</);

    await page.getByRole("button", { name: "Dark" }).click();
    await expect(page.getByRole("button", { name: "Dark" })).toBeVisible();
    await expect(page.getByText(/Most used languages/i).first()).toBeVisible();
  });
});
